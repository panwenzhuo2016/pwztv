package com.fongmi.android.tv.model;

import android.text.TextUtils;

import androidx.collection.ArrayMap;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.source.HomeLoader;
import com.fongmi.android.tv.api.source.SourceHealth;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.exception.ExtractException;
import com.fongmi.android.tv.player.Source;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.DiagnosticLog;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Sniffer;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Prefers;
import com.github.catvod.utils.Util;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.function.IntFunction;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.Call;
import okhttp3.Response;

public class SiteViewModel extends ViewModel {

    private final List<Future<?>> searchFuture;
    private final ExecutorService executor;
    private final AtomicInteger taskId;
    private Future<Result> future;
    private final AtomicInteger searchGeneration = new AtomicInteger();
    private final HashMap<Site, Integer> searchRanks = new HashMap<>();
    private final List<Site> searchPending = new ArrayList<>();

    public final MutableLiveData<Result> result;
    public final MutableLiveData<Result> player;
    public final MutableLiveData<Result> search;
    public final MutableLiveData<Integer> searchRemaining;
    public final MutableLiveData<Result> action;

    public SiteViewModel() {
        taskId = new AtomicInteger(0);
        result = new MutableLiveData<>();
        player = new MutableLiveData<>();
        search = new MutableLiveData<>();
        searchRemaining = new MutableLiveData<>(0);
        action = new MutableLiveData<>();
        searchFuture = new ArrayList<>();
        executor = Executors.newSingleThreadExecutor();
    }

    public SiteViewModel init() {
        search.setValue(null);
        result.setValue(null);
        player.setValue(null);
        action.setValue(null);
        return this;
    }

    // 首页单源最多等待八秒并自动选择可用来源。
    public void homeContent() {
        int id = taskId.incrementAndGet();
        if (future != null) future.cancel(true);
        if (executor.isShutdown()) return;
        VodConfig vod = VodConfig.get();
        Config config = vod.getConfig();
        Site initial = vod.getHome();
        // 按评分降序排列并保留同分来源原顺序。
        List<Site> ranked = SourceRating.order(vod.getSites());
        // 按当前来源起点轮转且同轮仅尝试一次。
        List<Site> sites = HomeLoader.ordered(ranked, null,
                site -> !site.isHide() && SourceHealth.get().available("home:" + site.getKey()));
        if (initial != null) {
            sites.remove(initial);
            sites.add(0, initial);
        }
        // 配置单源首页总耗时上限和内容校验。
        HomeLoader<Site, Result> loader = new HomeLoader<>(Constant.TIMEOUT_HOME, App::submit,
                value -> value.getList().stream().anyMatch(item -> !item.getId().isEmpty() && !item.getName().isEmpty()));
        FutureTask<Result> task = new FutureTask<>(() -> {
            HomeDiagnostics diagnostics = new HomeDiagnostics();
            boolean cached = false;
            try {
                // 按来源和分类参数生成独立的缓存键。
                String cacheKey = HomeCache.key(initial, "home", "", Map.of());
                // 获取设备上的首页缓存。
                // 读取已缓存的首页或分类内容。
                Result snapshot = HomeCache.get().read(cacheKey);
                cached = snapshot != null && !snapshot.getList().isEmpty();
                // 获取设备上的首页缓存。
                // 为首页结果生成有大小上限的内容摘要。
                byte[] cachedFingerprint = cached ? HomeCache.get().fingerprint(snapshot) : null;
                // 先显示当前来源的缓存内容。
                if (cached) postCachedHome(id, config, initial, snapshot);
                // 超时或空内容即换源并取消上一来源请求。
                HomeLoader.Outcome<Site, Result> loaded = loader.load(sites, site -> {
                    // 绑定单个首页来源的内容加载任务。
                    return new HomeRequest(connection -> {
                        try {
                            // 使用捕获的来源和可取消连接加载首页。
                            return loadHome(site, connection);
                        } catch (Exception error) {
                            // 优先保存程序异常并保留片源域名。
                            diagnostics.capture(site.getKey(), site.getApi(), error);
                            throw error;
                        }
                    });
                }, () -> taskId.get() == id && !Thread.currentThread().isInterrupted(), (site, reason) -> {
                    SourceHealth.get().fail("home:" + site.getKey());
                    // 汇总本轮各类来源失败次数。
                    diagnostics.failed(reason);
                });
                // 每轮只导出一次结果汇总及代表异常。
                // 按异常标记写入脱敏诊断缓冲。
                DiagnosticLog.record("home", diagnostics.report(loaded == null ? null : loaded.source().getKey()), true);
                boolean unchanged = false;
                if (loaded != null && taskId.get() == id && !Thread.currentThread().isInterrupted()) {
                    loaded.value().setKey(loaded.source().getKey());
                    // 过滤分类及影片并保留原分页信息。
                    ContentFilter.apply(loaded.value());
                    if (cachedFingerprint != null && initial.equals(loaded.source())) {
                        // 获取设备上的首页缓存。
                        // 为首页结果生成有大小上限的内容摘要。
                        byte[] freshFingerprint = HomeCache.get().fingerprint(loaded.value());
                        unchanged = freshFingerprint != null && Arrays.equals(cachedFingerprint, freshFingerprint);
                    }
                    if (!unchanged) {
                        // 按来源和分类参数生成独立的缓存键。
                        String freshKey = HomeCache.key(loaded.source(), "home", "", Map.of());
                        // 获取设备上的首页缓存。
                        // 原子保存有效内容并限制磁盘占用。
                        HomeCache.get().write(freshKey, loaded.value());
                    }
                }
                // 在主线程确认首页轮次并同步来源和内容。
                postHome(id, config, initial, loaded, cached, unchanged);
                return loaded == null ? Result.empty() : loaded.value();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                SpiderDebug.log("home", "key=%s,interrupted=true", initial.getKey());
            } catch (CancellationException e) {
                SpiderDebug.log("home", "key=%s,replaced=true", initial.getKey());
            } catch (Exception e) {
                // 汇总本轮各类来源失败次数。
                diagnostics.failed(e.getClass().getSimpleName());
                // 优先保存程序异常并保留片源域名。
                diagnostics.capture(initial.getKey(), initial.getApi(), e);
                // 每轮只导出一次结果汇总及代表异常。
                // 按异常标记写入脱敏诊断缓冲。
                DiagnosticLog.record("home", diagnostics.report(null), true);
                // 在主线程确认首页轮次并同步来源和内容。
                postHome(id, config, initial, null, cached, false);
            }
            return Result.empty();
        });
        future = task;
        executor.execute(task);
    }

    // 先显示当前来源的缓存内容。
    private void postCachedHome(int id, Config config, Site initial, Result snapshot) {
        App.post(() -> {
            VodConfig vod = VodConfig.get();
            if (taskId.get() != id || vod.getConfig() != config || !initial.equals(vod.getHome())) return;
            snapshot.setKey(initial.getKey());
            result.setValue(snapshot);
        });
    }

    // 在主线程确认首页轮次并同步来源和内容。
    private void postHome(int id, Config config, Site initial, HomeLoader.Outcome<Site, Result> loaded, boolean cached, boolean unchanged) {
        App.post(() -> {
            VodConfig vod = VodConfig.get();
            if (taskId.get() != id || vod.getConfig() != config || !initial.equals(vod.getHome())) return;
            if (loaded == null) {
                if (!cached) result.setValue(Result.error(ResUtil.getString(R.string.error_home_unavailable)));
                return;
            }
            SourceHealth.get().success("home:" + loaded.source().getKey());
            if (!initial.equals(loaded.source())) {
                vod.setHome(loaded.source());
                Notify.show(ResUtil.getString(R.string.home_source_switched, loaded.source().getName()));
            }
            loaded.value().setKey(loaded.source().getKey());
            if (!unchanged) result.setValue(loaded.value());
            List<Vod> covers = new ArrayList<>(loaded.value().getList());
            App.execute(() -> {
                // 预存已加载首页影片的原始封面。
                if (taskId.get() == id && loaded.source().equals(VodConfig.get().getHome())) ImgUtil.prefetch(covers);
            });
        });
    }

    // 使用捕获的来源和可取消连接加载首页。
    private Result loadHome(Site site, HomeRequest connection) throws Exception {
        if (site.getType() == 3) {
            Spider spider = site.recent().spider();
            boolean crash = Prefers.getBoolean("crash");
            String homeContent = crash ? "" : spider.homeContent(true);
            String homeVideoContent = crash ? "" : spider.homeVideoContent();
            Prefers.put("crash", false);
            SpiderDebug.log("home", homeContent);
            SpiderDebug.log("homeVideo", homeVideoContent);
            Result result = Result.fromJson(homeContent);
            List<Vod> list = Result.fromJson(homeVideoContent).getList();
            if (!list.isEmpty()) result.setList(list);
            // 按来源配置整理首页分类和筛选项。
            setTypes(site, result);
            return result;
        } else if (site.getType() == 4) {
            ArrayMap<String, String> params = new ArrayMap<>();
            params.put("filter", "true");
            if (site.getExt().startsWith("http")) {
                // 登记连接使超时和换源能立即取消网络请求。
                try (Response response = connection.execute(OkHttp.newCall(site.getExt()))) {
                    String extend = response.body().string();
                    // 保留配置原值并允许加载后更新扩展内容。
                    if (!extend.isEmpty()) site.setExt(extend);
                }
            }
            // 复用采集请求并支持首页连接取消。
            String homeContent = call(site, params, connection);
            SpiderDebug.log("home", homeContent);
            Result result = Result.fromJson(homeContent);
            // 按来源配置整理首页分类和筛选项。
            setTypes(site, result);
            return result;
        } else {
            // 登记连接使超时和换源能立即取消网络请求。
            try (Response response = connection.execute(OkHttp.newCall(site.getApi(), site.getHeader()))) {
                String homeContent = response.body().string();
                SpiderDebug.log("home", homeContent);
                Result result = Result.fromType(site.getType(), homeContent);
                // 按来源配置整理首页分类和筛选项。
                setTypes(site, result);
                // 按需补全详情并纳入首页连接取消范围。
                fetchPic(site, result, connection);
                return result;
            }
        }
    }

    public void categoryContent(String key, String tid, String page, boolean filter, HashMap<String, String> extend) {
        // 读取指定来源的分类内容。
        execute(result, () -> loadCategory(VodConfig.get().getSite(key), tid, page, filter, extend));
    }

    // 读取指定来源的分类内容。
    Result loadCategory(Site site, String tid, String page, boolean filter, HashMap<String, String> extend) throws Exception {
        String key = site.getKey();
        SpiderDebug.log("category", "key=%s,tid=%s,page=%s,filter=%s,extend=%s", key, tid, page, filter, extend);
        if (site.getType() == 3) {
            Spider spider = site.recent().spider();
            String categoryContent = spider.categoryContent(tid, page, filter, extend);
            SpiderDebug.log("category", categoryContent);
            // 过滤分类及影片并保留原分页信息。
            return ContentFilter.apply(Result.fromJson(categoryContent));
        } else {
            ArrayMap<String, String> params = new ArrayMap<>();
            if (site.getType() == 1 && !extend.isEmpty()) params.put("f", App.gson().toJson(extend));
            if (site.getType() == 4) params.put("ext", Util.base64(App.gson().toJson(extend), Util.URL_SAFE));
            params.put("ac", site.getType() == 0 ? "videolist" : "detail");
            params.put("t", tid);
            params.put("pg", page);
            // 复用采集请求并保持非首页请求行为。
            String categoryContent = call(site, params);
            SpiderDebug.log("category", categoryContent);
            // 过滤分类及影片并保留原分页信息。
            return ContentFilter.apply(Result.fromType(site.getType(), categoryContent));
        }
    }

    public void detailContent(String key, String id) {
        // 捕获本次任务避免新请求替换等待中的结果。
        execute(result, () -> {
            Site site = VodConfig.get().getSite(key);
            SpiderDebug.log("detail", "key=%s,id=%s", key, id);
            if (site.isEmpty() && "push_agent".equals(key)) {
                Vod vod = new Vod();
                vod.setId(id);
                vod.setName(id);
                vod.setPlayUrl(id);
                vod.setPlayFrom(ResUtil.getString(R.string.push));
                vod.setPic(ResUtil.getString(R.string.push_image));
                Source.get().parse(vod.setFlags());
                return Result.vod(vod);
            } else if (site.getType() == 3) {
                Spider spider = site.recent().spider();
                String detailContent = spider.detailContent(Arrays.asList(id));
                SpiderDebug.log("detail", detailContent);
                Result result = Result.fromJson(detailContent);
                Source.get().parse(result.getVod().setFlags());
                return result;
            } else {
                ArrayMap<String, String> params = new ArrayMap<>();
                params.put("ac", site.getType() == 0 ? "videolist" : "detail");
                params.put("ids", id);
                // 复用采集请求并保持非首页请求行为。
                String detailContent = call(site, params);
                SpiderDebug.log("detail", detailContent);
                Result result = Result.fromType(site.getType(), detailContent);
                Source.get().parse(result.getVod().setFlags());
                return result;
            }
        });
    }

    // 获取播放地址并记录来源解析耗时。
    public void playerContent(String key, String flag, String id) {
        // 捕获本次任务避免新请求替换等待中的结果。
        execute(player, () -> {
            long sourceStarted = android.os.SystemClock.elapsedRealtime();
            try {
            Source.get().stop();
            Site site = VodConfig.get().getSite(key);
            SpiderDebug.log("player", "key=%s,flag=%s,id=%s", key, flag, id);
            if (site.getType() == 3) {
                Spider spider = site.recent().spider();
                String playerContent = spider.playerContent(flag, id, VodConfig.get().getFlags());
                SpiderDebug.log("player", playerContent);
                Result result = Result.fromJson(playerContent);
                if (result.getFlag().isEmpty()) result.setFlag(flag);
                // 解析播放地址并明确拒绝已移除的协议。
                result.setUrl(Source.get().fetch(result));
                result.setHeader(site.getHeader());
                result.setKey(key);
                return result;
            } else if (site.getType() == 4) {
                ArrayMap<String, String> params = new ArrayMap<>();
                params.put("play", id);
                params.put("flag", flag);
                // 复用采集请求并保持非首页请求行为。
                String playerContent = call(site, params);
                SpiderDebug.log("player", playerContent);
                Result result = Result.fromJson(playerContent);
                if (result.getFlag().isEmpty()) result.setFlag(flag);
                // 解析播放地址并明确拒绝已移除的协议。
                result.setUrl(Source.get().fetch(result));
                result.setHeader(site.getHeader());
                return result;
            } else if (site.isEmpty() && "push_agent".equals(key)) {
                Result result = new Result();
                result.setUrl(id);
                result.setParse(0);
                result.setFlag(flag);
                // 解析播放地址并明确拒绝已移除的协议。
                result.setUrl(Source.get().fetch(result));
                SpiderDebug.log("player", result.toString());
                return result;
            } else {
                Result result = new Result();
                result.setUrl(id);
                result.setFlag(flag);
                result.setHeader(site.getHeader());
                result.setPlayUrl(site.getPlayUrl());
                // 先应用排除规则再识别视频地址。
                result.setParse(Sniffer.isVideoFormat(id) && result.getPlayUrl().isEmpty() ? 0 : 1);
                // 解析播放地址并明确拒绝已移除的协议。
                result.setUrl(Source.get().fetch(result));
                SpiderDebug.log("player", result.toString());
                return result;
            }
            } finally {
                long elapsed = Math.max(0, android.os.SystemClock.elapsedRealtime() - sourceStarted);
                // 保存不包含影片地址的播放性能摘要。
                DiagnosticLog.playbackMetric("session=" + sourceStarted + " stage=source duration_ms=" + elapsed);
            }
        });
    }

    // 启动新一轮搜索并隔离旧请求结果。
    public void searchContent(List<Site> sites, String keyword, boolean quick) {
        // 取消旧搜索并使其迟到结果失效。
        stopSearch();
        int generation = searchGeneration.get();
        // 按评分降序排列并保留同分来源原顺序。
        List<Site> searchOrder = SourceRating.order(sites);
        for (int i = 0; i < searchOrder.size(); i++) searchRanks.putIfAbsent(searchOrder.get(i), i);
        searchPending.addAll(searchOrder);
        searchRemaining.setValue(searchOrder.size());
        // 后台搜索并仅发布本轮有效结果。
        // 分开排队接口和插件搜索避免互相阻塞。
        searchOrder.forEach(site -> searchFuture.add(App.submitSourceSearch(SearchTask.create(this, site, keyword, quick).run(generation), Integer.valueOf(3).equals(site.getType()))));
    }

    // 仅在当前搜索轮次发布异步返回结果。
    public void publishSearch(int generation, Result result) {
        App.post(() -> {
            if (generation != searchGeneration.get()) return;
            search.setValue(result);
        });
    }

    // 结束当前来源并更新本轮搜索进度。
    public void finishSearch(int generation, Site site) {
        App.post(() -> {
            if (generation != searchGeneration.get()) return;
            searchPending.remove(site);
            Integer remaining = searchRemaining.getValue();
            if (remaining != null && remaining > 0) searchRemaining.setValue(remaining - 1);
        });
    }

    // 按当前评分和本轮初始顺序比较来源。
    public int compareSearchPriority(Site left, Site right) {
        // 读取来源的本机评分，未评分返回负数。
        int leftScore = SourceRating.score(left);
        // 读取来源的本机评分，未评分返回负数。
        int rightScore = SourceRating.score(right);
        int comparison = Integer.compare(rightScore, leftScore);
        if (comparison != 0) return comparison;
        return Integer.compare(searchRanks.getOrDefault(left, Integer.MAX_VALUE),
                searchRanks.getOrDefault(right, Integer.MAX_VALUE));
    }

    // 查找当前可用的最高评分候选。
    public int bestSitePosition(int count, IntFunction<Site> sites) {
        int best = -1;
        for (int i = 0; i < count; i++) {
            // 按当前评分和本轮初始顺序比较来源。
            if (best < 0 || compareSearchPriority(sites.apply(i), sites.apply(best)) < 0) best = i;
        }
        return best;
    }

    // 判断更高优先级来源是否仍在搜索。
    public boolean hasPendingBefore(Site candidate) {
        for (Site site : searchPending) {
            // 按当前评分和本轮初始顺序比较来源。
            if (compareSearchPriority(site, candidate) < 0) return true;
        }
        return false;
    }

    public void searchContent(Site site, String keyword, boolean quick, String page) {
        // 捕获本次任务避免新请求替换等待中的结果。
        execute(result, () -> {
            // 过滤分类及影片并保留原分页信息。
            // 按来源类型执行搜索并限制接口等待。
            return ContentFilter.apply(SearchTask.create(this, site, keyword, quick, page).call());
        });
    }

    public void action(String key, String action) {
        // 捕获本次任务避免新请求替换等待中的结果。
        execute(this.action, () -> {
            Site site = VodConfig.get().getSite(key);
            SpiderDebug.log("action", "key=%s,action=%s", key, action);
            if (site.getType() == 3) return Result.fromJson(site.recent().spider().action(action));
            if (site.getType() == 4) return Result.fromJson(OkHttp.string(action));
            return Result.empty();
        });
    }

    // 复用采集请求并保持非首页请求行为。
    public String call(Site site, ArrayMap<String, String> params) throws IOException {
        // 复用采集请求并支持首页连接取消。
        return call(site, params, null);
    }

    // 为搜索接口请求设置有限等待时间。
    public String callSearch(Site site, ArrayMap<String, String> params, long timeout) throws IOException {
        // 复用采集请求并支持搜索超时。
        return call(site, params, null, timeout);
    }

    // 复用采集请求并支持首页连接取消。
    private String call(Site site, ArrayMap<String, String> params, HomeRequest connection) throws IOException {
        // 复用采集请求并支持搜索超时。
        return call(site, params, connection, 0);
    }

    // 复用采集请求并支持搜索超时。
    private String call(Site site, ArrayMap<String, String> params, HomeRequest connection, long timeout) throws IOException {
        if (!site.getExt().isEmpty()) params.put("extend", site.getExt());
        Call get = OkHttp.newCall(site.getApi(), site.getHeader(), params);
        Call post = OkHttp.newCall(site.getApi(), site.getHeader(), OkHttp.toBody(params));
        Call selected = site.getExt().length() <= 1000 ? get : post;
        if (timeout > 0) selected.timeout().timeout(timeout, TimeUnit.MILLISECONDS);
        // 登记连接使超时和换源能立即取消网络请求。
        try (Response response = connection == null ? selected.execute() : connection.execute(selected)) {
            return response.body().string();
        }
    }

    // 为搜索等请求按需补全影片详情。
    public Result fetchPic(Site site, Result result) throws Exception {
        // 按需补全详情并纳入首页连接取消范围。
        return fetchPic(site, result, null);
    }

    // 为搜索补图请求设置有限等待时间。
    public Result fetchSearchPic(Site site, Result result, long timeout) throws Exception {
        // 按需补全详情并支持搜索超时。
        return fetchPic(site, result, null, timeout);
    }

    // 按需补全详情并纳入首页连接取消范围。
    private Result fetchPic(Site site, Result result, HomeRequest connection) throws Exception {
        // 按需补全详情并支持搜索超时。
        return fetchPic(site, result, connection, 0);
    }

    // 按需补全详情并支持搜索超时。
    private Result fetchPic(Site site, Result result, HomeRequest connection, long timeout) throws Exception {
        if (site.getType() > 2 || result.getList().isEmpty() || !result.getVod().getPic().isEmpty()) return result;
        ArrayList<String> ids = new ArrayList<>();
        List<String> categories = site.getCategories();
        Collection<String> allowed = categories.size() > 1 ? new HashSet<>(categories) : categories;
        for (Vod item : result.getList()) if (allowed.isEmpty() || allowed.contains(item.getTypeName())) ids.add(item.getId());
        if (ids.isEmpty()) return result.clear();
        ArrayMap<String, String> params = new ArrayMap<>();
        params.put("ac", site.getType() == 0 ? "videolist" : "detail");
        params.put("ids", TextUtils.join(",", ids));
        Call call = OkHttp.newCall(site.getApi(), site.getHeader(), params);
        if (timeout > 0) call.timeout().timeout(timeout, TimeUnit.MILLISECONDS);
        // 登记连接使超时和换源能立即取消网络请求。
        try (Response response = connection == null ? call.execute() : connection.execute(call)) {
            result.setList(Result.fromType(site.getType(), response.body().string()).getList());
            return result;
        }
    }

    // 按来源配置整理首页分类和筛选项。
    private void setTypes(Site site, Result result) {
        List<Class> original = result.getTypes();
        Map<String, List<com.fongmi.android.tv.bean.Filter>> filters = result.getFilters();
        for (Class type : original) {
            String id = type.getTypeId();
            if (filters.containsKey(id)) type.setFilters(filters.get(id));
        }
        List<String> categories = site.getCategories();
        if (categories.isEmpty()) return;
        Map<String, List<Class>> byName = new HashMap<>();
        for (Class type : original) {
            byName.computeIfAbsent(type.getTypeName(), key -> new ArrayList<>()).add(type);
        }
        List<Class> types = new ArrayList<>();
        for (String category : categories) {
            if (category == null && !original.isEmpty()) throw new NullPointerException();
            List<Class> matching = byName.get(category);
            if (matching != null) types.addAll(matching);
        }
        types = List.copyOf(types);
        if (!types.isEmpty()) result.setTypes(types);
    }

    // 捕获本次任务避免新请求替换等待中的结果。
    private void execute(MutableLiveData<Result> result, Callable<Result> callable) {
        int currentId = taskId.incrementAndGet();
        if (future != null && !future.isDone()) future.cancel(true);
        if (executor.isShutdown()) return;
        Future<Result> newFuture = App.submit(callable);
        future = newFuture;
        executor.execute(() -> {
            try {
                Result taskResult = newFuture.get(Constant.TIMEOUT_VOD, TimeUnit.MILLISECONDS);
                if (taskId.get() != currentId) return;
                result.postValue(taskResult);
            } catch (CancellationException ignored) {
            } catch (Throwable e) {
                if (taskId.get() != currentId) return;
                if (e.getCause() instanceof ExtractException) result.postValue(Result.error(e.getCause().getMessage()));
                else result.postValue(Result.empty());
                // 将异常堆栈同时交给本机诊断适配器。
                SpiderDebug.log(e);
            }
        });
    }

    // 取消旧搜索并使其迟到结果失效。
    public void stopSearch() {
        searchGeneration.incrementAndGet();
        searchFuture.forEach(future -> future.cancel(true));
        searchFuture.clear();
        searchRanks.clear();
        searchPending.clear();
        searchRemaining.setValue(0);
    }

    // 销毁页面时取消首页轮次并终止请求。
    @Override
    protected void onCleared() {
        super.onCleared();
        taskId.incrementAndGet();
        if (future != null) future.cancel(true);
        if (executor != null) executor.shutdownNow();
    }
}
