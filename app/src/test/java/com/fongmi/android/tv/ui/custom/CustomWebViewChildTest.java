package com.fongmi.android.tv.ui.custom;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.impl.ParseCallback;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class CustomWebViewChildTest {
    // 派生网页先登记再启动，确保后续可统一释放。
    @Test public void registersChildBeforeStartingIt() throws Exception {
        CustomWebView parent = mock(CustomWebView.class, CALLS_REAL_METHODS);
        CustomWebView child = mock(CustomWebView.class);
        App app = mock(App.class);
        ParseCallback callback = mock(ParseCallback.class);
        @SuppressWarnings("unchecked") Consumer<CustomWebView> listener = mock(Consumer.class);
        Field field = CustomWebView.class.getDeclaredField("callback");
        field.setAccessible(true);
        field.set(parent, callback);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return true;
        }).when(parent).post(any(Runnable.class));
        // 关联派生网页以便解析结束时统一释放。
        parent.trackChildren(listener);
        try (var apps = mockStatic(App.class); var views = mockStatic(CustomWebView.class)) {
            apps.when(App::get).thenReturn(app);
            views.when(() -> CustomWebView.create(app)).thenReturn(child);
            Method method = CustomWebView.class.getDeclaredMethod("onParseAdd", Map.class, String.class);
            method.setAccessible(true);
            // 子页面启动失败时回退当前解析任务。
            method.invoke(parent, Map.of(), "https://example.org/player");
            var order = inOrder(listener, child);
            order.verify(listener).accept(child);
            order.verify(child).start(any(), any(), anyMap(), eq("https://example.org/player"), any(), eq(callback), eq(false));
        }
    }
}
