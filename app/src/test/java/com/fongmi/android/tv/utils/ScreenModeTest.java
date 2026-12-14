package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import android.app.UiModeManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;

import androidx.preference.PreferenceManager;

import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class ScreenModeTest {

    // 反查手动选择并验证自动识别及保存失败。
    @Test
    public void persistsChoiceAndDetectsDevice() {
        Context context = mock(Context.class);
        SharedPreferences preferences = mock(SharedPreferences.class);
        SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);
        UiModeManager manager = mock(UiModeManager.class);
        PackageManager packages = mock(PackageManager.class);
        AtomicReference<String> stored = new AtomicReference<>("AUTO");
        AtomicReference<String> pending = new AtomicReference<>();
        AtomicBoolean commit = new AtomicBoolean(true);
        when(preferences.getString(eq("screen_mode"), anyString())).thenAnswer(call -> stored.get());
        when(preferences.edit()).thenReturn(editor);
        when(editor.putString(eq("screen_mode"), anyString())).thenAnswer(call -> {
            pending.set(call.getArgument(1));
            return editor;
        });
        when(editor.commit()).thenAnswer(call -> {
            if (commit.get()) stored.set(pending.get());
            return commit.get();
        });
        when(context.getSystemService(Context.UI_MODE_SERVICE)).thenReturn(manager);
        when(context.getPackageManager()).thenReturn(packages);
        try (MockedStatic<PreferenceManager> defaults = mockStatic(PreferenceManager.class)) {
            defaults.when(() -> PreferenceManager.getDefaultSharedPreferences(context)).thenReturn(preferences);
            when(manager.getCurrentModeType()).thenReturn(Configuration.UI_MODE_TYPE_NORMAL);
            // 判断统一包应使用哪种设备界面。
            assertFalse(ScreenMode.isTelevision(context));
            when(manager.getCurrentModeType()).thenReturn(Configuration.UI_MODE_TYPE_TELEVISION);
            // 判断统一包应使用哪种设备界面。
            assertTrue(ScreenMode.isTelevision(context));
            when(manager.getCurrentModeType()).thenReturn(Configuration.UI_MODE_TYPE_NORMAL);
            when(packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK)).thenReturn(true);
            // 判断统一包应使用哪种设备界面。
            assertTrue(ScreenMode.isTelevision(context));
            stored.set("UNKNOWN");
            // 读取用户选择的界面模式。
            assertEquals(ScreenMode.Choice.AUTO, ScreenMode.selected(context));
            // 保存并反查用户选择的界面模式。
            assertTrue(ScreenMode.save(context, ScreenMode.Choice.MOBILE));
            // 读取用户选择的界面模式。
            assertEquals(ScreenMode.Choice.MOBILE, ScreenMode.selected(context));
            // 判断统一包应使用哪种设备界面。
            assertFalse(ScreenMode.isTelevision(context));
            when(packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK)).thenReturn(false);
            // 保存并反查用户选择的界面模式。
            assertTrue(ScreenMode.save(context, ScreenMode.Choice.TELEVISION));
            // 读取用户选择的界面模式。
            assertEquals(ScreenMode.Choice.TELEVISION, ScreenMode.selected(context));
            // 判断统一包应使用哪种设备界面。
            assertTrue(ScreenMode.isTelevision(context));
            commit.set(false);
            // 保存并反查用户选择的界面模式。
            assertFalse(ScreenMode.save(context, ScreenMode.Choice.MOBILE));
            // 读取用户选择的界面模式。
            assertEquals(ScreenMode.Choice.TELEVISION, ScreenMode.selected(context));
        }
    }
}
