package com.fongmi.android.tv.player;

import android.util.Log;

import com.fongmi.android.tv.ui.custom.CustomWebView;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class WebViewReleaseTest {
    // 安卓9的封面回调先于延迟销毁完成。
    @Test public void android9KeepsViewUntilQueuedPosterCallbackRuns() {
        List<Runnable> queue = new ArrayList<>();
        AtomicLong delay = new AtomicLong();
        AtomicInteger destroyed = new AtomicInteger();
        // 安卓9延迟销毁网页以等待已排队的封面回调。
        WebViewRelease.schedule(28, destroyed::incrementAndGet, (action, millis) -> {
            queue.add(action);
            delay.set(millis);
        });
        assertEquals(0, destroyed.get());
        assertEquals(5000, delay.get());
        assertEquals(1, queue.size());
        Runnable posterCallback = () -> assertEquals(0, destroyed.get());
        posterCallback.run();
        queue.get(0).run();
        assertEquals(1, destroyed.get());
    }

    // 其他安卓版本保持原有的立即释放时机。
    @Test public void otherAndroidVersionsReleaseImmediately() {
        for (int sdk : new int[]{24, 27, 29, 35}) {
            AtomicInteger destroyed = new AtomicInteger();
            // 安卓9延迟销毁网页以等待已排队的封面回调。
            WebViewRelease.schedule(sdk, destroyed::incrementAndGet, (action, millis) -> fail("unexpected delay"));
            assertEquals(1, destroyed.get());
        }
    }

    // 先停止加载再保留封面回调，超时后释放网页。
    @Test public void legacyReleaseStopsImmediatelyAndDestroysAfterGrace() {
        CustomWebView view = mock(CustomWebView.class);
        List<Runnable> queue = new ArrayList<>();
        // 停止网页并确保最终只销毁一次。
        WebViewRelease.release(view, 28, (action, millis) -> queue.add(action));
        verify(view).stop(false);
        verify(view, never()).destroy();
        assertEquals(1, queue.size());
        queue.get(0).run();
        queue.get(0).run();
        verify(view, times(1)).destroy();
    }

    // 调度失败时仍释放网页，迟到任务不重复销毁。
    @Test public void schedulingFailureStillDestroysExactlyOnce() {
        CustomWebView view = mock(CustomWebView.class);
        List<Runnable> queue = new ArrayList<>();
        try (var logs = mockStatic(Log.class)) {
            // 停止网页并确保最终只销毁一次。
            WebViewRelease.release(view, 28, (action, millis) -> {
                queue.add(action);
                throw new IllegalStateException("post failed");
            });
            verify(view).stop(false);
            verify(view).destroy();
            queue.get(0).run();
            verify(view, times(1)).destroy();
        }
    }

    // 停止网页失败时仍安排延迟销毁。
    @Test public void stopFailureStillSchedulesReleaseOnAndroid9() {
        CustomWebView view = mock(CustomWebView.class);
        doThrow(new IllegalStateException("stop failed")).when(view).stop(false);
        List<Runnable> queue = new ArrayList<>();
        try (var logs = mockStatic(Log.class)) {
            // 停止网页并确保最终只销毁一次。
            WebViewRelease.release(view, 28, (action, millis) -> queue.add(action));
            assertEquals(1, queue.size());
            verify(view, never()).destroy();
            queue.get(0).run();
            verify(view).destroy();
        }
    }
}
