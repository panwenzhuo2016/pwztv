package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import com.fongmi.android.tv.App;

import org.junit.Test;
import org.mockito.MockedStatic;

public class UnifiedDeviceModeTest {

    // 验证统一包按系统设备模式选择界面。
    @Test
    public void selectsInterfaceFromSystemMode() {
        App app = mock(App.class);
        try (MockedStatic<App> application = mockStatic(App.class);
             MockedStatic<ScreenMode> mode = mockStatic(ScreenMode.class)) {
            application.when(App::get).thenReturn(app);
            mode.when(() -> ScreenMode.isTelevision(app)).thenReturn(true);
            // 判断当前页面是否使用电视模式。
            assertTrue(Util.isLeanback());
            // 判断当前页面是否使用手机模式。
            assertFalse(Util.isMobile());
            mode.when(() -> ScreenMode.isTelevision(app)).thenReturn(false);
            // 判断当前页面是否使用电视模式。
            assertFalse(Util.isLeanback());
            // 判断当前页面是否使用手机模式。
            assertTrue(Util.isMobile());
        }
    }
}
