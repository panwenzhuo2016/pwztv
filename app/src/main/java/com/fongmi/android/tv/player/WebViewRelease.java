package com.fongmi.android.tv.player;

import android.os.Build;

import com.fongmi.android.tv.ui.custom.CustomWebView;
import com.fongmi.android.tv.utils.FailureGuard;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

final class WebViewRelease {
    private static final long ANDROID_9_GRACE_MS = TimeUnit.SECONDS.toMillis(5);

    // 只提供网页释放调度入口。
    private WebViewRelease() {}

    // 停止网页并确保最终只销毁一次。
    static void release(CustomWebView view, int sdk, BiConsumer<Runnable, Long> post) {
        // 隔离可恢复异常并返回是否完成当前操作。
        FailureGuard.run("parse.webStop", () -> view.stop(false));
        AtomicBoolean destroyed = new AtomicBoolean();
        Runnable destroy = () -> {
            // 隔离可恢复异常并返回是否完成当前操作。
            if (destroyed.compareAndSet(false, true)) FailureGuard.run("parse.webDestroy", view::destroy);
        };
        // 安卓9延迟销毁网页以等待已排队的封面回调。
        if (!FailureGuard.run("parse.webSchedule", () -> schedule(sdk, destroy, post))) destroy.run();
    }

    // 安卓9延迟销毁网页以等待已排队的封面回调。
    static void schedule(int sdk, Runnable destroy, BiConsumer<Runnable, Long> post) {
        if (sdk == Build.VERSION_CODES.P) post.accept(destroy, ANDROID_9_GRACE_MS);
        else destroy.run();
    }
}
