package com.fongmi.android.tv.ui.activity;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.content.Intent;
import android.widget.FrameLayout;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.ViewProgressBinding;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.player.PlaybackRetry;
import com.fongmi.android.tv.ui.custom.ProgressLayout;

import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;

public class VideoAutoSwitchTest {

    // 验证失败后的重试仍请求原来源。
    @Test
    public void playbackFailureRetriesOriginalSite() throws Exception {
        for (String name : new String[]{"VideoActivity", "TvVideoActivity"}) {
            Class<?> type;
            try {
                type = Class.forName(getClass().getPackage().getName() + "." + name);
            } catch (ClassNotFoundException ignored) {
                continue;
            }
            // 验证失败后的重试仍请求原来源。
            verifyOriginalRetry(type);
        }
    }

    // 验证失败后的重试仍请求原来源。
    private void verifyOriginalRetry(Class<?> type) throws Exception {
        Activity activity = (Activity) mock(type, CALLS_REAL_METHODS);
        Intent intent = mock(Intent.class);
        doReturn(intent).when(activity).getIntent();
        when(intent.getStringExtra("key")).thenReturn("original");
        when(intent.getStringExtra("id")).thenReturn("movie");
        PlaybackRetry retry = mock(PlaybackRetry.class);
        SiteViewModel model = mock(SiteViewModel.class);
        // 注入播放器测试依赖。
        put(activity, "mRetry", retry);
        // 注入播放器测试依赖。
        put(activity, "mViewModel", model);
        // 注入播放器测试依赖。
        put(activity, "mFallback", mock(type.getDeclaredField("mFallback").getType()));
        Object quick = mock(type.getDeclaredField("mQuickAdapter").getType());
        // 注入播放器测试依赖。
        put(activity, "mQuickAdapter", quick);
        Object parse = mock(type.getDeclaredField("mParseAdapter").getType());
        if (nameIsMobile(type)) when(parse.getClass().getMethod("isEmpty").invoke(parse)).thenReturn(true);
        // 注入播放器测试依赖。
        put(activity, "mParseAdapter", parse);
        Object binding = mock(type.getDeclaredField("mBinding").getType());
        ViewProgressBinding progress = mock(ViewProgressBinding.class);
        when(progress.getRoot()).thenReturn(mock(FrameLayout.class));
        // 注入播放器测试依赖。
        put(binding, "progress", progress);
        Object widget = mock(binding.getClass().getField("widget").getType());
        // 注入播放器测试依赖。
        put(widget, "error", mock(widget.getClass().getField("error").getType()));
        if (!nameIsMobile(type)) {
            // 注入播放器测试依赖。
            put(widget, "text", mock(widget.getClass().getField("text").getType()));
        }
        // 注入播放器测试依赖。
        put(binding, "widget", widget);
        // 注入播放器测试依赖。
        put(activity, "mBinding", binding);
        Method check = type.getDeclaredMethod("checkSearch", boolean.class);
        check.setAccessible(true);
        try (MockedStatic<App> app = mockStatic(App.class)) {
            check.invoke(activity, false);
            ArgumentCaptor<Runnable> action = ArgumentCaptor.forClass(Runnable.class);
            verify(retry).schedule(action.capture());
            action.getValue().run();
            verify(model).detailContent("original", "movie");
            verify(model, never()).searchContent(any(), any(), any(Boolean.class));
            // 验证候选来源能从加载界面显示。
            verifyCandidateVisible(type, activity, binding, retry);
        }
    }

    // 验证候选来源能从加载界面显示。
    private void verifyCandidateVisible(Class<?> type, Activity activity, Object binding, PlaybackRetry retry) throws Exception {
        when(retry.active()).thenReturn(true);
        ProgressLayout layout = mock(ProgressLayout.class);
        when(layout.isContent()).thenReturn(false);
        // 注入播放器测试依赖。
        put(binding, "progressLayout", layout);
        // 注入播放器测试依赖。
        put(binding, "quick", mock(binding.getClass().getField("quick").getType()));
        if (nameIsMobile(type)) {
            android.widget.TextView name = mock(binding.getClass().getField("name").getType().asSubclass(android.widget.TextView.class));
            when(name.getText()).thenReturn("movie");
            // 注入播放器测试依赖。
            put(binding, "name", name);
        } else {
            android.view.View part = mock(binding.getClass().getField("part").getType().asSubclass(android.view.View.class));
            when(part.getTag()).thenReturn("movie");
            // 注入播放器测试依赖。
            put(binding, "part", part);
        }
        Vod candidate = mock(Vod.class);
        when(candidate.getSiteKey()).thenReturn("other");
        when(candidate.getName()).thenReturn("movie");
        Result result = mock(Result.class);
        when(result.getList()).thenReturn(new ArrayList<>(Collections.singletonList(candidate)));
        Method search = type.getDeclaredMethod("setSearch", Result.class);
        search.setAccessible(true);
        search.invoke(activity, result);
        verify(layout).showContent();
        verify(activity.getIntent(), never()).putExtra("key", "other");
    }

    // 判断是否为手机播放器。
    private boolean nameIsMobile(Class<?> type) {
        return type.getSimpleName().equals("VideoActivity");
    }

    // 注入播放器测试依赖。
    private void put(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
