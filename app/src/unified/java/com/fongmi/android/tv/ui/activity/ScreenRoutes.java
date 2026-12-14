package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Context;

import com.fongmi.android.tv.utils.Util;

public final class ScreenRoutes {

    // 获取首页类型。
    public static Class<? extends Activity> home() {
        // 判断当前页面是否使用电视模式。
        return Util.isLeanback() ? TvHomeActivity.class : MobileHomeActivity.class;
    }

    // 获取文件选择页面类型。
    public static Class<? extends Activity> file() {
        // 判断当前页面是否使用电视模式。
        return Util.isLeanback() ? TvFileActivity.class : FileActivity.class;
    }

    // 获取直播页面类型。
    public static Class<? extends Activity> live() {
        // 判断当前页面是否使用电视模式。
        return Util.isLeanback() ? TvLiveActivity.class : MobileLiveActivity.class;
    }

    // 获取电视投屏页面类型。
    public static Class<? extends Activity> cast() {
        return TvCastActivity.class;
    }

    // 判断当前页面是否为直播页。
    public static boolean isLive(Activity activity) {
        return activity instanceof TvLiveActivity || activity instanceof MobileLiveActivity;
    }

    // 打开直播页面。
    public static void startLive(Context context) {
        // 判断当前页面是否使用电视模式。
        if (Util.isLeanback()) {
            // 打开电视直播页面。
            TvLiveActivity.start(context);
        } else {
            // 打开手机直播页面。
            MobileLiveActivity.start(context);
        }
    }

    // 打开视频播放页面。
    public static void startVideo(Activity activity, String url) {
        // 判断当前页面是否使用电视模式。
        if (Util.isLeanback()) {
            // 打开电视视频播放页面。
            TvVideoActivity.start(activity, url);
        } else {
            VideoActivity.start(activity, url);
        }
    }
}
