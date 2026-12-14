package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ScreenMode;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class ScreenModeDialog {

    // 绑定统一包的界面模式设置。
    public static void bind(Activity activity, View container, TextView value) {
        if (!"unified".equals(BuildConfig.FLAVOR_mode)) {
            container.setVisibility(View.GONE);
            return;
        }
        container.setVisibility(View.VISIBLE);
        // 读取用户选择的界面模式。
        value.setText(activity.getResources().getStringArray(R.array.screen_mode_options)[ScreenMode.selected(activity).ordinal()]);
        // 显示界面模式选择。
        container.setOnClickListener(view -> show(activity));
    }

    // 显示界面模式选择。
    private static void show(Activity activity) {
        String[] options = activity.getResources().getStringArray(R.array.screen_mode_options);
        // 读取用户选择的界面模式。
        int selected = ScreenMode.selected(activity).ordinal();
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.setting_screen_mode)
                .setSingleChoiceItems(options, selected, (dialog, which) -> {
                    // 应用所选界面模式并重新打开应用。
                    if (apply(activity, which)) dialog.dismiss();
                })
                .show();
    }

    // 应用所选界面模式并重新打开应用。
    private static boolean apply(Activity activity, int index) {
        ScreenMode.Choice[] choices = ScreenMode.Choice.values();
        if (index < 0 || index >= choices.length) return false;
        // 读取用户选择的界面模式。
        ScreenMode.Choice previous = ScreenMode.selected(activity);
        ScreenMode.Choice next = choices[index];
        if (previous == next) return true;
        Intent launch = activity.getPackageManager().getLaunchIntentForPackage(activity.getPackageName());
        if (launch == null) {
            Log.w("ScreenMode", "mode=" + next + " launcher is unavailable");
            Notify.show(R.string.screen_mode_failed);
            return false;
        }
        // 保存并反查用户选择的界面模式。
        if (!ScreenMode.save(activity, next)) {
            // 保存并反查用户选择的界面模式。
            if (!ScreenMode.save(activity, previous)) Log.e("ScreenMode", "mode=" + previous + " rollback failed");
            Notify.show(R.string.screen_mode_failed);
            return false;
        }
        try {
            // 刷新应用的界面资源配置。
            App.get().refreshScreenConfiguration();
            activity.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            return true;
        } catch (RuntimeException error) {
            Log.w("ScreenMode", "mode=" + next + " restart failed", error);
            // 保存并反查用户选择的界面模式。
            if (!ScreenMode.save(activity, previous)) Log.e("ScreenMode", "mode=" + previous + " rollback failed");
            try {
                // 刷新应用的界面资源配置。
                App.get().refreshScreenConfiguration();
            } catch (RuntimeException rollbackError) {
                Log.e("ScreenMode", "mode=" + previous + " resource rollback failed", rollbackError);
            }
            Notify.show(R.string.screen_mode_failed);
            return false;
        }
    }
}
