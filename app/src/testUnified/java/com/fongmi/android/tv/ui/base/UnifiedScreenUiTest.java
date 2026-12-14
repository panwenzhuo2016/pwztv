package com.fongmi.android.tv.ui.base;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;

import com.fongmi.android.tv.utils.Util;

import org.junit.Test;
import org.mockito.MockedStatic;

import me.jessyan.autosize.AutoSizeConfig;

public class UnifiedScreenUiTest {

    // 验证切换手机和电视时调整自动缩放。
    @Test
    public void togglesAutoSizeForSelectedMode() {
        Activity activity = mock(Activity.class);
        AutoSizeConfig config = mock(AutoSizeConfig.class);
        try (MockedStatic<Util> mode = mockStatic(Util.class);
             MockedStatic<AutoSizeConfig> autosize = mockStatic(AutoSizeConfig.class)) {
            autosize.when(AutoSizeConfig::getInstance).thenReturn(config);
            mode.when(Util::isLeanback).thenReturn(false);
            when(config.isStop()).thenReturn(false);
            // 按界面模式配置自动缩放。
            ScreenUi.configureAutoSize(activity);
            verify(config).stop(activity);
            mode.when(Util::isLeanback).thenReturn(true);
            when(config.isStop()).thenReturn(true);
            // 按界面模式配置自动缩放。
            ScreenUi.configureAutoSize(activity);
            verify(config).restart();
        }
    }
}
