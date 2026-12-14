package com.fongmi.android.tv.ui.base;

import android.content.res.Resources;
import android.util.Log;

import androidx.appcompat.app.AppCompatActivity;

import com.fongmi.android.tv.utils.Util;

import me.jessyan.autosize.AutoSizeCompat;

public final class ScreenUi {

    // 按设备类型配置页面恢复。
    public static void installFragmentFactory(AppCompatActivity activity) {
        activity.getSupportFragmentManager().setFragmentFactory(new TvFragmentFactory());
    }

    // 按设备类型设置页面显示。
    public static void prepare(AppCompatActivity activity) {
        Util.hideSystemUI(activity);
    }

    // 按设备类型处理页面资源。
    public static Resources resources(AppCompatActivity activity, Resources resources) {
        try {
            AutoSizeCompat.autoConvertDensityOfGlobal(resources);
        } catch (Exception error) {
            Log.w("ScreenUi", "screen=" + activity.getClass().getSimpleName() + " resource scaling failed", error);
        }
        return resources;
    }

    // 按设备类型处理配置变化。
    public static void configurationChanged(AppCompatActivity activity) {
        Util.hideSystemUI(activity);
    }

    // 按设备类型处理窗口焦点。
    public static void windowFocusChanged(AppCompatActivity activity, boolean hasFocus) {
        if (hasFocus) Util.hideSystemUI(activity);
    }
}
