package com.fongmi.android.tv;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mockStatic;

import com.fongmi.android.tv.utils.Util;

import org.junit.Test;
import org.mockito.MockedStatic;

public class ProductTest {

    // 验证手机和电视构建设备类型不变。
    @Test
    public void deviceTypeMatchesDeviceBuild() {
        if ("unified".equals(BuildConfig.FLAVOR_mode)) {
            try (MockedStatic<Util> mode = mockStatic(Util.class)) {
                mode.when(Util::isLeanback).thenReturn(false);
                // 按界面类型返回设备类型。
                assertEquals(1, Product.getDeviceType());
                mode.when(Util::isLeanback).thenReturn(true);
                // 按界面类型返回设备类型。
                assertEquals(0, Product.getDeviceType());
            }
            return;
        }
        int expected = "leanback".equals(BuildConfig.FLAVOR_mode) ? 0 : 1;
        // 按界面类型返回设备类型。
        assertEquals(expected, Product.getDeviceType());
    }
}
