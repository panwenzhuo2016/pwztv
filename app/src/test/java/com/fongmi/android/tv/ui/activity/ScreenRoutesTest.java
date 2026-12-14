package com.fongmi.android.tv.ui.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.Mockito.mockStatic;

import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.utils.Util;

import org.junit.Test;
import org.mockito.MockedStatic;

public class ScreenRoutesTest {

    // 验证设备构建选择对应首页和文件页面。
    @Test
    public void selectsPagesForDeviceBuild() {
        if ("unified".equals(BuildConfig.FLAVOR_mode)) {
            try (MockedStatic<Util> mode = mockStatic(Util.class)) {
                mode.when(Util::isLeanback).thenReturn(false);
                // 获取首页类型。
                assertEquals("MobileHomeActivity", ScreenRoutes.home().getSimpleName());
                // 获取文件选择页面类型。
                assertEquals("FileActivity", ScreenRoutes.file().getSimpleName());
                mode.when(Util::isLeanback).thenReturn(true);
                // 获取首页类型。
                assertEquals("TvHomeActivity", ScreenRoutes.home().getSimpleName());
                // 获取文件选择页面类型。
                assertEquals("TvFileActivity", ScreenRoutes.file().getSimpleName());
            }
            return;
        }
        String prefix = "leanback".equals(BuildConfig.FLAVOR_mode) ? "Tv" : "Mobile";
        // 获取首页类型。
        assertEquals(prefix + "HomeActivity", ScreenRoutes.home().getSimpleName());
        // 获取文件选择页面类型。
        assertEquals("leanback".equals(BuildConfig.FLAVOR_mode) ? "TvFileActivity" : "FileActivity",
                ScreenRoutes.file().getSimpleName());
    }

    // 验证空页面不会被识别为直播页。
    @Test
    public void nullIsNotLivePage() {
        // 判断当前页面是否为直播页。
        assertFalse(ScreenRoutes.isLive(null));
    }
}
