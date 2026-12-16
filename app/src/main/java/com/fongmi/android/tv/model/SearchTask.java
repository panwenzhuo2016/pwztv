package com.fongmi.android.tv.model;

import androidx.collection.ArrayMap;

import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.utils.FailureGuard;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.utils.Trans;

import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class SearchTask implements Callable<Result> {

    private static final long MAX_REQUEST_MS = TimeUnit.SECONDS.toMillis(12);
    private static final long MAX_PLUGIN_MS = TimeUnit.SECONDS.toMillis(20);
    private static final ScheduledExecutorService DEADLINES = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "search-deadline");
        thread.setDaemon(true);
        return thread;
    });

    private final SiteViewModel model;
    private final String keyword;
    private final boolean quick;
    private final String page;
    private final Site site;

    public static SearchTask create(SiteViewModel model, Site site, String keyword, boolean quick) {
        return new SearchTask(model, site, keyword, quick, "1");
    }

    public static SearchTask create(SiteViewModel model, Site site, String keyword, boolean quick, String page) {
        return new SearchTask(model, site, keyword, quick, page);
    }

    private SearchTask(SiteViewModel model, Site site, String keyword, boolean quick, String page) {
        this.keyword = Trans.t2s(keyword);
        this.model = model;
        this.quick = quick;
        this.page = page;
        this.site = site;
    }

    // 后台搜索并仅发布本轮有效结果。
    public Runnable run(int generation) {
        return () -> {
            Thread worker = Thread.currentThread();
            Object guard = new Object();
            AtomicBoolean active = new AtomicBoolean(true), expired = new AtomicBoolean(false);
            ScheduledFuture<?> deadline = null;
            if (Integer.valueOf(3).equals(site.getType())) {
                long timeout = Math.max(1000, Math.min(site.getTimeout(), MAX_PLUGIN_MS));
                deadline = DEADLINES.schedule(() -> {
                    synchronized (guard) {
                        if (active.get()) {
                            expired.set(true);
                            worker.interrupt();
                        }
                    }
                }, timeout, TimeUnit.MILLISECONDS);
            }
            try {
                // 按来源类型执行搜索并限制接口等待。
                Result result = call();
                if (Thread.currentThread().isInterrupted()) return;
                // 仅在当前搜索轮次发布异步返回结果。
                // 过滤分类及影片并保留原分页信息。
                model.publishSearch(generation, ContentFilter.apply(result));
            } catch (Exception | LinkageError error) {
                if (error instanceof InterruptedException) Thread.currentThread().interrupt();
                // 使用系统日志避免再次进入诊断适配器。
                FailureGuard.report("search:" + site.getKey(), error);
            } finally {
                synchronized (guard) {
                    active.set(false);
                    if (deadline != null) deadline.cancel(false);
                }
                if (expired.get()) Thread.interrupted();
                // 结束当前来源并更新本轮搜索进度。
                model.finishSearch(generation, site);
            }
        };
    }

    // 按来源类型执行搜索并限制接口等待。
    @Override
    public Result call() throws Exception {
        if (quick && !site.isQuickSearch()) return Result.empty();
        boolean hasPage = !page.equals("1");
        if (site.getType() == 3) {
            String searchContent = hasPage ? site.spider().searchContent(keyword, quick, page) : site.spider().searchContent(keyword, quick);
            SpiderDebug.log("search", "site=%s,keyword=%s,quick=%s,page=%s\n%s", site.getName(), keyword, quick, page, searchContent.trim());
            Result result = Result.fromJson(searchContent);
            for (Vod vod : result.getList()) vod.setSite(site);
            return result;
        } else {
            ArrayMap<String, String> params = new ArrayMap<>();
            params.put("wd", keyword);
            params.put("quick", String.valueOf(quick));
            params.put("extend", "");
            if (hasPage) params.put("pg", page);
            long timeout = Math.max(1000, Math.min(site.getTimeout(), MAX_REQUEST_MS));
            // 为搜索接口请求设置有限等待时间。
            String searchContent = model.callSearch(site, params, timeout);
            SpiderDebug.log("search", "site=%s,keyword=%s,quick=%s,page=%s\n%s", site.getName(), keyword, quick, page, searchContent.trim());
            // 为搜索等请求按需补全影片详情。
            // 为搜索补图请求设置有限等待时间。
            Result result = model.fetchSearchPic(site, Result.fromType(site.getType(), searchContent), timeout);
            for (Vod vod : result.getList()) vod.setSite(site);
            return result;
        }
    }
}
