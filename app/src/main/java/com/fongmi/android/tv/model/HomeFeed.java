package com.fongmi.android.tv.model;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.utils.ImgUtil;
import com.github.catvod.crawler.SpiderDebug;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;

public final class HomeFeed {
    private static final int MAX_ITEMS = 16, MIN_ITEMS = 4;
    private static final Set<String> PRIMARY_TYPES = Set.of("电影", "電影", "电视剧", "電視劇", "剧集", "劇集", "连续剧", "連續劇", "综艺", "綜藝", "动漫", "動漫");
    private final ArrayDeque<Class> queue = new ArrayDeque<>();
    private final SiteViewModel model;
    private final Site site;
    private final BiConsumer<Class, List<Vod>> append;
    private Future<?> task;
    private int generation;
    private volatile boolean closed;
    // 跳过超时分类并忽略迟到结果。
    private final Runnable timeout = this::expire;

    // 准备当前来源的全部有效分类。
    public HomeFeed(SiteViewModel model, Site site, Result home, BiConsumer<Class, List<Vod>> append) {
        this.model = model;
        this.site = site;
        this.append = append;
        // 优先排列来源已有的大类并保留其余分类。
        queue.addAll(categories(home.getTypes()));
    }

    // 优先排列来源已有的大类并保留其余分类。
    static List<Class> categories(List<Class> types) {
        List<Class> ordered = new ArrayList<>(), remaining = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Class type : types) {
            if (type == null || type.isHome() || type.isFolder() || type.getTypeName().isBlank() || type.getTypeId().isBlank()) continue;
            if (!ids.add(type.getTypeId())) continue;
            if (PRIMARY_TYPES.contains(type.getTypeName().trim())) ordered.add(type);
            else remaining.add(type);
        }
        ordered.addAll(remaining);
        return ordered;
    }

    // 选取可直接打开的首张精选海报。
    public static Vod featured(List<Vod> items) {
        for (Vod item : items) {
            if (item != null && !item.isAction() && !item.isFolder() && !item.getName().isEmpty() && !item.getPic().isEmpty()) return item;
        }
        return null;
    }

    // 排除重复影片和不适合横滑的功能入口。
    static List<Vod> unique(List<Vod> items, Set<String> seen) {
        List<Vod> row = new ArrayList<>();
        for (Vod item : items) {
            if (item == null || item.isAction() || item.isFolder() || item.getName().isBlank() || item.getId().isEmpty()) continue;
            if (seen.add(item.getId())) row.add(item);
            if (row.size() == MAX_ITEMS) break;
        }
        return row;
    }

    // 接近末行时只请求下一个分类首页。
    public void next() {
        if (closed || task != null || site != VodConfig.get().getHome()) return;
        if (queue.isEmpty()) return;
        Class type = queue.remove();
        int token = ++generation;
        Set<String> existing = new HashSet<>();
        task = App.submit(() -> {
            List<Vod> row = new ArrayList<>();
            try {
                HashMap<String, String> params = new HashMap<>();
                for (Filter filter : type.getFilters()) if (filter.getInit() != null) params.put(filter.getKey(), filter.getInit());
                // 按来源和分类参数生成独立的缓存键。
                String firstKey = HomeCache.key(site, type.getTypeId(), "1", params);
                // 获取设备上的首页缓存。
                // 读取已缓存的首页或分类内容。
                Result cached = HomeCache.get().read(firstKey);
                if (cached != null) {
                    // 排除重复影片和不适合横滑的功能入口。
                    row.addAll(unique(cached.getList(), existing));
                    if (row.size() < MIN_ITEMS && cached.getPageCount() > 1) {
                        // 按来源和分类参数生成独立的缓存键。
                        String secondKey = HomeCache.key(site, type.getTypeId(), "2", params);
                        // 获取设备上的首页缓存。
                        // 读取已缓存的首页或分类内容。
                        Result more = HomeCache.get().read(secondKey);
                        // 排除重复影片和不适合横滑的功能入口。
                        if (more != null) row.addAll(unique(more.getList(), existing));
                    }
                    if (!row.isEmpty()) {
                        List<Vod> saved = new ArrayList<>(row.subList(0, Math.min(row.size(), MAX_ITEMS)));
                        // 先显示仍属于当前来源的缓存片单。
                        App.post(() -> showCached(token, type, saved));
                    }
                }
                row.clear();
                existing.clear();
                // 读取指定来源的分类内容。
                Result result = model.loadCategory(site, type.getTypeId(), "1", true, params);
                if (result != null) {
                    // 获取设备上的首页缓存。
                    // 原子保存有效内容并限制磁盘占用。
                    HomeCache.get().write(firstKey, result);
                    // 排除重复影片和不适合横滑的功能入口。
                    row.addAll(unique(result.getList(), existing));
                    if (row.size() < MIN_ITEMS && result.getPageCount() > 1 && !Thread.currentThread().isInterrupted()) {
                        // 读取指定来源的分类内容。
                        Result more = model.loadCategory(site, type.getTypeId(), "2", true, params);
                        if (more != null) {
                            // 按来源和分类参数生成独立的缓存键。
                            String secondKey = HomeCache.key(site, type.getTypeId(), "2", params);
                            // 获取设备上的首页缓存。
                            // 原子保存有效内容并限制磁盘占用。
                            HomeCache.get().write(secondKey, more);
                            // 排除重复影片和不适合横滑的功能入口。
                            row.addAll(unique(more.getList(), existing));
                        }
                    }
                }
            } catch (Exception error) {
                if (Thread.currentThread().isInterrupted()) return;
                SpiderDebug.log("home", "site=%s,type=%s,error=%s", site.getKey(), type.getTypeId(), error.getClass().getSimpleName());
            }
            // 只把当前轮次的非空片单送回首页。
            App.post(() -> deliver(token, type, row.subList(0, Math.min(row.size(), MAX_ITEMS))));
        });
        App.post(timeout, Constant.TIMEOUT_HOME);
    }

    // 先显示仍属于当前来源的缓存片单。
    private void showCached(int token, Class type, List<Vod> row) {
        if (token != generation || site != VodConfig.get().getHome()) return;
        append.accept(type, row);
    }

    // 只把当前轮次的非空片单送回首页。
    private void deliver(int token, Class type, List<Vod> row) {
        if (token != generation) return;
        App.removeCallbacks(timeout);
        task = null;
        if (site != VodConfig.get().getHome()) return;
        if (row.isEmpty()) {
            // 接近末行时只请求下一个分类首页。
            next();
            return;
        }
        append.accept(type, row);
        List<Vod> covers = new ArrayList<>(row);
        App.execute(() -> {
            // 预存已加载首页影片的原始封面。
            if (!closed && site == VodConfig.get().getHome()) ImgUtil.prefetch(covers);
        });
    }

    // 跳过超时分类并忽略迟到结果。
    private void expire() {
        generation++;
        if (task != null) task.cancel(true);
        task = null;
        // 接近末行时只请求下一个分类首页。
        next();
    }

    // 换源或退出时取消剩余片单。
    public void close() {
        closed = true;
        queue.clear();
        App.removeCallbacks(timeout);
        generation++;
        if (task != null) task.cancel(true);
        task = null;
    }
}
