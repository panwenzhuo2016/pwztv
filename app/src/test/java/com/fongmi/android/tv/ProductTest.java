package com.fongmi.android.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ProductTest {

    // 验证手机和电视构建设备类型不变。
    @Test
    public void deviceTypeMatchesDeviceBuild() {
        int expected = "leanback".equals(BuildConfig.FLAVOR_mode) ? 0 : 1;
        // 按界面类型返回设备类型。
        assertEquals(expected, Product.getDeviceType());
    }
}
