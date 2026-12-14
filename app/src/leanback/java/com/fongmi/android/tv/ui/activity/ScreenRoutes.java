package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Context;

public final class ScreenRoutes {

    // 获取首页类型。
    public static Class<? extends Activity> home() {
        return TvHomeActivity.class;
    }

    // 获取文件选择页面类型。
    public static Class<? extends Activity> file() {
        return TvFileActivity.class;
    }

    // 判断当前页面是否为直播页。
    public static boolean isLive(Activity activity) {
        return activity instanceof TvLiveActivity;
    }

    // 打开直播页面。
    public static void startLive(Context context) {
        // 打开电视直播页面。
        TvLiveActivity.start(context);
    }

    // 打开视频播放页面。
    public static void startVideo(Activity activity, String url) {
        // 打开电视视频播放页面。
        TvVideoActivity.start(activity, url);
    }
}
