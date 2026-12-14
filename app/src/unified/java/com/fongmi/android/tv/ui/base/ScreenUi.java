package com.fongmi.android.tv.ui.base;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Build;
import android.util.Log;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.appcompat.app.AppCompatActivity;

import com.fongmi.android.tv.utils.Util;

import me.jessyan.autosize.AutoSizeCompat;
import me.jessyan.autosize.AutoSizeConfig;

public final class ScreenUi {

    // 按界面模式配置自动缩放。
    public static void configureAutoSize(Activity activity) {
        try {
            AutoSizeConfig config = AutoSizeConfig.getInstance();
            // 判断当前页面是否使用电视模式。
            if (Util.isLeanback()) {
                if (config.isStop()) config.restart();
            } else if (!config.isStop()) {
                config.stop(activity);
            }
        } catch (RuntimeException error) {
            Log.w("ScreenUi", "screen=" + activity.getClass().getSimpleName() + " autosize setup failed", error);
        }
    }

    // 按设备类型配置页面恢复。
    public static void installFragmentFactory(AppCompatActivity activity) {
        // 判断当前页面是否使用电视模式。
        if (Util.isLeanback()) activity.getSupportFragmentManager().setFragmentFactory(new TvFragmentFactory());
    }

    // 按设备类型设置页面显示。
    public static void prepare(AppCompatActivity activity) {
        // 判断当前页面是否使用电视模式。
        if (Util.isLeanback()) {
            Util.hideSystemUI(activity);
            return;
        }
        EdgeToEdge.enable(activity, SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.getWindow().setStatusBarContrastEnforced(false);
            activity.getWindow().setNavigationBarContrastEnforced(false);
        }
    }

    // 按设备类型处理页面资源。
    public static Resources resources(AppCompatActivity activity, Resources resources) {
        // 判断当前页面是否使用电视模式。
        if (!Util.isLeanback()) return resources;
        try {
            AutoSizeCompat.autoConvertDensityOfGlobal(resources);
        } catch (Exception error) {
            Log.w("ScreenUi", "screen=" + activity.getClass().getSimpleName() + " resource scaling failed", error);
        }
        return resources;
    }

    // 按设备类型处理配置变化。
    public static void configurationChanged(AppCompatActivity activity) {
        // 判断当前页面是否使用电视模式。
        if (Util.isLeanback()) Util.hideSystemUI(activity);
    }

    // 按设备类型处理窗口焦点。
    public static void windowFocusChanged(AppCompatActivity activity, boolean hasFocus) {
        // 判断当前页面是否使用电视模式。
        if (hasFocus && Util.isLeanback()) Util.hideSystemUI(activity);
    }
}
