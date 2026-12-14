package com.fongmi.android.tv.model;

import androidx.arch.core.executor.ArchTaskExecutor;
import androidx.arch.core.executor.TaskExecutor;
import com.fongmi.android.tv.App;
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
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class SearchProgressTest {
    // 搜索评分只接受片名包含关键词的有效结果。
    @Test public void unrelatedResultsAreNotRatedAsSuccess() {
        Result result = mock(Result.class);
        Vod item = mock(Vod.class);
        when(result.getList()).thenReturn(List.of(item));
        when(item.getName()).thenReturn("Movie 1212");
        try (MockedStatic<Trans> converter = mockStatic(Trans.class)) {
            converter.when(() -> Trans.t2s(anyString())).thenAnswer(call -> call.getArgument(0));
            // 判断返回内容是否匹配当前搜索词。
            assertTrue(SearchTask.matchesKeyword("1212", result));
            // 判断返回内容是否匹配当前搜索词。
            assertFalse(SearchTask.matchesKeyword("unrelated", result));
            // 判断返回内容是否匹配当前搜索词。
            assertFalse(SearchTask.matchesKeyword(" ", result));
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
             MockedStatic<SearchTask> factory = mockStatic(SearchTask.class)) {
            app.when(() -> App.post(any(Runnable.class))).thenAnswer(call -> {
                call.<Runnable>getArgument(0).run();
                return null;
            });
            app.when(() -> App.submitSearch(any(Runnable.class))).thenAnswer(call -> {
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
                    return (Runnable) () -> owner.finishSearch(generation, site, false);
                });
                return task;
            });
            SiteViewModel model = new SiteViewModel();
            List<Site> sites = List.of(mock(Site.class), mock(Site.class));
            // 启动新一轮搜索并隔离旧请求结果。
            model.searchContent(sites, "test", false);
            assertEquals(Integer.valueOf(2), model.searchRemaining.getValue());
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
            assertEquals(Integer.valueOf(0), model.searchRemaining.getValue());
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
            verify(model).finishSearch(7, site, false);
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(8, site, true);
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(9, site, true);
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(10, site, false);
            verify(model).publishSearch(eq(7), any(Result.class), eq(site), isNull());
            verify(model, never()).publishSearch(eq(8), any(Result.class), eq(site), any());
        }
    }
}
