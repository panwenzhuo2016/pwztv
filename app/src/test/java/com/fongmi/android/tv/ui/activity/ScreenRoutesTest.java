package com.fongmi.android.tv.ui.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import com.fongmi.android.tv.BuildConfig;

import org.junit.Test;

public class ScreenRoutesTest {

    // 验证设备构建选择对应首页和文件页面。
    @Test
    public void selectsPagesForDeviceBuild() {
        String prefix = "leanback".equals(BuildConfig.FLAVOR_mode) ? "Tv" : "";
        // 获取首页类型。
        assertEquals(prefix + "HomeActivity", ScreenRoutes.home().getSimpleName());
        // 获取文件选择页面类型。
        assertEquals(prefix + "FileActivity", ScreenRoutes.file().getSimpleName());
    }

    // 验证空页面不会被识别为直播页。
    @Test
    public void nullIsNotLivePage() {
        // 判断当前页面是否为直播页。
        assertFalse(ScreenRoutes.isLive(null));
    }
}
