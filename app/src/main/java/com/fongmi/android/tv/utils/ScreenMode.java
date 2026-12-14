package com.fongmi.android.tv.utils;

import android.app.UiModeManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.fongmi.android.tv.BuildConfig;

public final class ScreenMode {

    private static final String KEY = "screen_mode";

    public enum Choice { AUTO, MOBILE, TELEVISION }

    // 读取用户选择的界面模式。
    public static Choice selected(Context context) {
        String value;
        try {
            value = PreferenceManager.getDefaultSharedPreferences(context).getString(KEY, Choice.AUTO.name());
        } catch (ClassCastException error) {
            Log.w("ScreenMode", "mode preference has an invalid type", error);
            return Choice.AUTO;
        }
        for (Choice choice : Choice.values()) if (choice.name().equals(value)) return choice;
        return Choice.AUTO;
    }

    // 判断统一包应使用哪种设备界面。
    public static boolean isTelevision(Context context) {
        // 读取用户选择的界面模式。
        Choice choice = selected(context);
        if (choice == Choice.TELEVISION) return true;
        if (choice == Choice.MOBILE) return false;
        UiModeManager manager = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        return manager != null && manager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION
                || context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }

    // 为统一包设置匹配界面模式的资源配置。
    public static Context configure(Context context) {
        if (!"unified".equals(BuildConfig.FLAVOR_mode)) return context;
        // 判断统一包应使用哪种设备界面。
        int type = isTelevision(context) ? Configuration.UI_MODE_TYPE_TELEVISION : Configuration.UI_MODE_TYPE_NORMAL;
        Configuration override = new Configuration();
        override.uiMode = type;
        return context.createConfigurationContext(override);
    }

    // 保存并反查用户选择的界面模式。
    public static boolean save(Context context, Choice choice) {
        if (context == null || choice == null) return false;
        try {
            SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
            if (!preferences.edit().putString(KEY, choice.name()).commit()) return false;
            // 读取用户选择的界面模式。
            return selected(context) == choice;
        } catch (RuntimeException error) {
            Log.w("ScreenMode", "mode=" + choice + " could not be saved", error);
            return false;
        }
    }
}
