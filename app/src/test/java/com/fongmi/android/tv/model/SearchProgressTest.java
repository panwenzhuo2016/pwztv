package com.fongmi.android.tv.model;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.utils.FailureGuard;
import com.github.catvod.utils.Trans;
import org.junit.Test;
import org.mockito.MockedStatic;
import java.lang.reflect.Field;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class SearchProgressTest {
    // 验证可中断插件超时后不再阻塞后续搜索。
    @Test public void interruptiblePluginDeadlineReleasesWorker() throws Exception {
        SiteViewModel model = mock(SiteViewModel.class);
        Site site = mock(Site.class);
        when(site.getType()).thenReturn(3);
        when(site.getTimeout()).thenReturn(1000L);
        when(site.getKey()).thenReturn("slow");
        SearchTask task = mock(SearchTask.class, CALLS_REAL_METHODS);
        Field ownerField = SearchTask.class.getDeclaredField("model");
        ownerField.setAccessible(true);
        ownerField.set(task, model);
        Field siteField = SearchTask.class.getDeclaredField("site");
        siteField.setAccessible(true);
        siteField.set(task, site);
        doAnswer(call -> {
            new java.util.concurrent.CountDownLatch(1).await();
            return mock(Result.class);
        }).when(task).call();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (MockedStatic<FailureGuard> guard = mockStatic(FailureGuard.class)) {
            // 后台搜索并仅发布本轮有效结果。
            executor.submit(task.run(7));
            assertEquals(Integer.valueOf(42), executor.submit(() -> 42).get(4, TimeUnit.SECONDS));
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(7, site);
        } finally {
            executor.shutdownNow();
        }
    }
    // 验证任务完成、取消及旧轮次不会错误更新进度。
    @Test public void tracksCompletionAndIgnoresCancelledGeneration() {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            @Override public void executeOnDiskIO(Runnable task) { task.run(); }
            @Override public void postToMainThread(Runnable task) { task.run(); }
            @Override public boolean isMainThread() { return true; }
        });
        List<Runnable> tasks = new ArrayList<>();
        try (MockedStatic<App> app = mockStatic(App.class);
             MockedStatic<SourceRating> ratings = mockStatic(SourceRating.class);
             MockedStatic<SearchTask> factory = mockStatic(SearchTask.class)) {
            ratings.when(() -> SourceRating.order(anyList())).thenAnswer(call -> call.getArgument(0));
            app.when(() -> App.post(any(Runnable.class))).thenAnswer(call -> {
                call.<Runnable>getArgument(0).run();
                return null;
            });
            app.when(() -> App.submitSourceSearch(any(Runnable.class), anyBoolean())).thenAnswer(call -> {
                tasks.add(call.getArgument(0));
                return mock(Future.class);
            });
            factory.when(() -> SearchTask.create(any(), any(), anyString(), anyBoolean())).thenAnswer(call -> {
                SiteViewModel owner = call.getArgument(0);
                Site site = call.getArgument(1);
                SearchTask task = mock(SearchTask.class);
                when(task.run(anyInt())).thenAnswer(invocation -> {
                    int generation = invocation.getArgument(0);
                    // 结束当前来源并更新本轮搜索进度。
                    return (Runnable) () -> owner.finishSearch(generation, site);
                });
                return task;
            });
            SiteViewModel model = new SiteViewModel();
            List<Site> sites = List.of(mock(Site.class), mock(Site.class));
            // 启动新一轮搜索并隔离旧请求结果。
            model.searchContent(sites, "test", false);
            assertEquals(Integer.valueOf(2), model.searchRemaining.getValue());
            // 按当前评分和本轮初始顺序比较来源。
            assertTrue(model.compareSearchPriority(sites.get(0), sites.get(1)) < 0);
            // 按当前评分和本轮初始顺序比较来源。
            assertTrue(model.compareSearchPriority(sites.get(1), mock(Site.class)) < 0);
            tasks.get(0).run();
            assertEquals(Integer.valueOf(1), model.searchRemaining.getValue());
            Runnable old = tasks.get(1);
            // 启动新一轮搜索并隔离旧请求结果。
            model.searchContent(sites, "new", false);
            assertEquals(Integer.valueOf(2), model.searchRemaining.getValue());
            old.run();
            assertEquals(Integer.valueOf(2), model.searchRemaining.getValue());
            tasks.get(2).run();
            assertEquals(Integer.valueOf(1), model.searchRemaining.getValue());
            tasks.get(3).run();
            assertEquals(Integer.valueOf(0), model.searchRemaining.getValue());
            // 取消旧搜索并使其迟到结果失效。
            model.stopSearch();
            // 按当前评分和本轮初始顺序比较来源。
            assertEquals(0, model.compareSearchPriority(sites.get(0), sites.get(1)));
            assertEquals(Integer.valueOf(0), model.searchRemaining.getValue());
        } finally {
            ArchTaskExecutor.getInstance().setDelegate(null);
        }
    }

    // 高分来源未完成时不得优先使用低分候选。
    @Test public void lowerScoredCandidateWaitsForHigherSource() {
        ArchTaskExecutor.getInstance().setDelegate(new TaskExecutor() {
            @Override public void executeOnDiskIO(Runnable task) { task.run(); }
            @Override public void postToMainThread(Runnable task) { task.run(); }
            @Override public boolean isMainThread() { return true; }
        });
        List<Runnable> tasks = new ArrayList<>();
        Site high = mock(Site.class), low = mock(Site.class), unknown = mock(Site.class);
        try (MockedStatic<App> app = mockStatic(App.class);
             MockedStatic<SourceRating> ratings = mockStatic(SourceRating.class);
             MockedStatic<SearchTask> factory = mockStatic(SearchTask.class)) {
            ratings.when(() -> SourceRating.order(anyList())).thenReturn(List.of(high, low, unknown));
            ratings.when(() -> SourceRating.score(high)).thenReturn(90);
            ratings.when(() -> SourceRating.score(low)).thenReturn(30);
            ratings.when(() -> SourceRating.score(unknown)).thenReturn(-1);
            app.when(() -> App.post(any(Runnable.class))).thenAnswer(call -> {
                call.<Runnable>getArgument(0).run();
                return null;
            });
            app.when(() -> App.submitSourceSearch(any(Runnable.class), anyBoolean())).thenAnswer(call -> {
                tasks.add(call.getArgument(0));
                return mock(Future.class);
            });
            factory.when(() -> SearchTask.create(any(), any(), anyString(), anyBoolean())).thenAnswer(call -> {
                SiteViewModel model = call.getArgument(0);
                Site site = call.getArgument(1);
                SearchTask task = mock(SearchTask.class);
                when(task.run(anyInt())).thenAnswer(invocation -> {
                    int generation = invocation.getArgument(0);
                    // 结束当前来源并更新本轮搜索进度。
                    return (Runnable) () -> model.finishSearch(generation, site);
                });
                return task;
            });
            SiteViewModel model = new SiteViewModel();
            // 启动新一轮搜索并隔离旧请求结果。
            model.searchContent(List.of(low, high, unknown), "test", true);
            List<Site> candidates = List.of(low, unknown, high);
            // 查找当前可用的最高评分候选。
            assertEquals(-1, model.bestSitePosition(0, candidates::get));
            // 查找当前可用的最高评分候选。
            assertEquals(2, model.bestSitePosition(candidates.size(), candidates::get));
            tasks.get(1).run();
            // 判断更高优先级来源是否仍在搜索。
            assertTrue(model.hasPendingBefore(low));
            // 判断更高优先级来源是否仍在搜索。
            assertTrue(model.hasPendingBefore(unknown));
            tasks.get(0).run();
            // 判断更高优先级来源是否仍在搜索。
            assertFalse(model.hasPendingBefore(low));
            // 判断更高优先级来源是否仍在搜索。
            assertFalse(model.hasPendingBefore(unknown));
            // 取消旧搜索并使其迟到结果失效。
            model.stopSearch();
        } finally {
            ArchTaskExecutor.getInstance().setDelegate(null);
        }
    }

    // 验证成功及失败均向搜索进度报告完成。
    @Test public void taskReportsCompletionOnSuccessAndFailure() throws Exception {
        SiteViewModel model = mock(SiteViewModel.class);
        Site site = mock(Site.class);
        when(site.getKey()).thenReturn("source");
        SearchTask task = mock(SearchTask.class, CALLS_REAL_METHODS);
        Field ownerField = SearchTask.class.getDeclaredField("model");
        ownerField.setAccessible(true);
        ownerField.set(task, model);
        Field siteField = SearchTask.class.getDeclaredField("site");
        siteField.setAccessible(true);
        siteField.set(task, site);
        try (MockedStatic<FailureGuard> guard = mockStatic(FailureGuard.class)) {
            doReturn(mock(Result.class)).doThrow(new IllegalStateException("failed"))
                    .doThrow(new SocketTimeoutException("timed out"))
                    .doThrow(new CancellationException("cancelled")).when(task).call();
            // 后台搜索并仅发布本轮有效结果。
            task.run(7).run();
            // 后台搜索并仅发布本轮有效结果。
            task.run(8).run();
            // 后台搜索并仅发布本轮有效结果。
            task.run(9).run();
            // 后台搜索并仅发布本轮有效结果。
            task.run(10).run();
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(7, site);
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(8, site);
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(9, site);
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(10, site);
            verify(model).publishSearch(eq(7), any(Result.class));
            verify(model, never()).publishSearch(eq(8), any(Result.class));
        }
    }
}
