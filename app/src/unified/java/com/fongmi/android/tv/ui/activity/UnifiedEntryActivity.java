package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;

import com.fongmi.android.tv.ui.base.ScreenUi;
import com.fongmi.android.tv.utils.Util;

public final class UnifiedEntryActivity extends Activity {

    // 按设备类型转发兼容入口。
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 按界面模式配置自动缩放。
        ScreenUi.configureAutoSize(this);
        Intent original = getIntent();
        ComponentName component = original.getComponent();
        boolean live = component != null && component.getClassName().equals(getPackageName() + ".ui.activity.LiveActivity");
        boolean cast = getPackageName().concat(".cast").equals(original.getAction())
                || component != null && component.getClassName().equals(getPackageName() + ".ui.activity.CastActivity");
        // 判断当前页面是否使用电视模式。
        if (cast && !Util.isLeanback()) {
            finish();
            return;
        }
        // 获取电视投屏页面类型。
        // 获取直播页面类型。
        // 获取首页类型。
        Class<? extends Activity> target = cast ? ScreenRoutes.cast() : live ? ScreenRoutes.live() : ScreenRoutes.home();
        // 桌面入口不将任务复用标记传给目标首页。
        startActivity(forwardIntent(original, target));
        finish();
    }

    // 桌面入口不将任务复用标记传给目标首页。
    private Intent forwardIntent(Intent original, Class<? extends Activity> target) {
        Intent next = new Intent(original).setClass(this, target);
        if (Intent.ACTION_MAIN.equals(original.getAction())
                && (original.hasCategory(Intent.CATEGORY_LAUNCHER) || original.hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER))) {
            next.setFlags(next.getFlags() & ~(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        }
        return next;
    }
}
