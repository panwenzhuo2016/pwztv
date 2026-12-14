package com.fongmi.android.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import android.text.TextUtils;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Util;

import org.junit.Test;
import org.mockito.MockedStatic;

public class ProductTest {

    // 对比电视海报原尺寸计算与统一规则。
    @Test public void televisionPosterSizeKeepsExistingDimensions() {
        try (MockedStatic<Setting> settings = mockStatic(Setting.class); MockedStatic<ResUtil> resources = mockStatic(ResUtil.class);
             MockedStatic<TextUtils> text = mockStatic(TextUtils.class)) {
            text.when(() -> TextUtils.isEmpty(any())).thenAnswer(call -> {
                CharSequence value = call.getArgument(0);
                return value == null || value.length() == 0;
            });
            resources.when(ResUtil::getScreenWidth).thenReturn(1920);
            resources.when(() -> ResUtil.dp2px(anyInt())).thenAnswer(call -> Math.round((int) call.getArgument(0) * 1.5f));
            for (int setting = 0; setting <= 4; setting++) {
                final int selected = setting;
                settings.when(Setting::getSize).thenReturn(selected);
                int columns = Math.abs(setting - 7);
                int space = Math.round(48 * 1.5f) + Math.round(16 * (columns - 1) * 1.5f);
                int width = (1920 - space) / columns;
                // 计算电视端视频卡片尺寸。
                assertArrayEquals(new int[]{width, (int) (width / 0.75f)}, Product.getSpec(Style.rect()));
            }
        }
    }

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
