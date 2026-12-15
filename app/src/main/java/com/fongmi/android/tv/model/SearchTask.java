package com.fongmi.android.tv.model;

import androidx.collection.ArrayMap;

import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.utils.FailureGuard;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.utils.Trans;

import java.util.concurrent.Callable;

public class SearchTask implements Callable<Result> {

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
            try {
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
                // 结束当前来源并更新本轮搜索进度。
                model.finishSearch(generation, site);
            }
        };
    }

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
            String searchContent = model.call(site, params);
            SpiderDebug.log("search", "site=%s,keyword=%s,quick=%s,page=%s\n%s", site.getName(), keyword, quick, page, searchContent.trim());
            // 为搜索等请求按需补全影片详情。
            Result result = model.fetchPic(site, Result.fromType(site.getType(), searchContent));
            for (Vod vod : result.getList()) vod.setSite(site);
            return result;
        }
    }
}
