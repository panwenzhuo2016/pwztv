package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import android.app.UiModeManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;

import androidx.preference.PreferenceManager;

import org.junit.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

public class UnifiedScreenConfigurationTest {

    // 验证自动及手动模式只覆盖设备类型。
    @Test
    public void wrapsContextForSelectedMode() {
        Context base = mock(Context.class);
        Context wrapped = mock(Context.class);
        SharedPreferences preferences = mock(SharedPreferences.class);
        UiModeManager manager = mock(UiModeManager.class);
        PackageManager packages = mock(PackageManager.class);
        when(base.getSystemService(Context.UI_MODE_SERVICE)).thenReturn(manager);
        when(manager.getCurrentModeType()).thenReturn(Configuration.UI_MODE_TYPE_NORMAL);
        when(base.getPackageManager()).thenReturn(packages);
        when(packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK)).thenReturn(true);
        when(preferences.getString(anyString(), anyString())).thenReturn("AUTO", "MOBILE", "TELEVISION");
        when(base.createConfigurationContext(any(Configuration.class))).thenReturn(wrapped);
        try (MockedStatic<PreferenceManager> defaults = mockStatic(PreferenceManager.class);
             MockedConstruction<Configuration> configurations = mockConstruction(Configuration.class)) {
            defaults.when(() -> PreferenceManager.getDefaultSharedPreferences(base)).thenReturn(preferences);
            int[] expected = {Configuration.UI_MODE_TYPE_TELEVISION, Configuration.UI_MODE_TYPE_NORMAL,
                              Configuration.UI_MODE_TYPE_TELEVISION};
            for (int i = 0; i < expected.length; i++) {
                // 为统一包设置匹配界面模式的资源配置。
                assertSame(wrapped, ScreenMode.configure(base));
                Configuration chosen = configurations.constructed().get(i);
                assertEquals(expected[i], chosen.uiMode & Configuration.UI_MODE_TYPE_MASK);
                assertEquals(0, chosen.uiMode & Configuration.UI_MODE_NIGHT_MASK);
            }
        }
    }
}
