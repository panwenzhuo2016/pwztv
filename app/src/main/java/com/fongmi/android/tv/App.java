package com.fongmi.android.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.HandlerCompat;

import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResourceBudget;
import com.fongmi.android.tv.utils.ScreenMode;
import com.fongmi.android.tv.api.source.ProbePreferences;
import com.fongmi.hook.Hook;
import com.github.catvod.Init;
import com.google.gson.Gson;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public class App extends Application implements Application.ActivityLifecycleCallbacks {

    private final ThreadPoolExecutor searchExecutor;
    private final ExecutorService executor;
    private final Handler handler;
    private static App instance;
    private Activity activity;
    private final Gson gson;
    private final long time;
    private ResourceBudget resourceBudget;
    private volatile Context screenContext;
    private Hook hook;
    private volatile boolean probePreferences;
    private final Map<String, SharedPreferences> isolatedPreferences = new ConcurrentHashMap<>();

    // 将检测进程的设置写入隔离到内存。
    public void isolateProbePreferences() {
        probePreferences = true;
        Init.set(this);
    }

    // 检测进程读取现有设置但不改写用户数据。
    @Override public SharedPreferences getSharedPreferences(String name, int mode) {
        if (!probePreferences) return super.getSharedPreferences(name, mode);
        // 复制原有设置供隔离检测读取。
        return isolatedPreferences.computeIfAbsent(name, key -> new ProbePreferences(super.getSharedPreferences(key, mode)));
    }

    // 初始化执行器并使用默认资源预算。
    public App() {
        instance = this;
        gson = new Gson();
        time = System.currentTimeMillis();
        executor = Executors.newFixedThreadPool(5);
        // 兼顾系统低内存标记和应用堆额度。
        resourceBudget = ResourceBudget.forDevice(false, 0);
        searchExecutor = (ThreadPoolExecutor) Executors.newFixedThreadPool(resourceBudget.searchThreads);
        handler = HandlerCompat.createAsync(Looper.getMainLooper());
    }

    public void setHook(Hook hook) {
        this.hook = hook;
    }

    // 绑定上下文后按设备能力设置并发。
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        // 刷新应用的界面资源配置。
        refreshScreenConfiguration();
        ActivityManager manager = (ActivityManager) base.getSystemService(Context.ACTIVITY_SERVICE);
        // 综合处理器数量与内存配置设备预算。
        resourceBudget = ResourceBudget.forDevice(manager != null && manager.isLowRamDevice(), manager == null ? 0 : manager.getMemoryClass(), Runtime.getRuntime().availableProcessors());
        // 调整搜索并发且保留所有排队任务。
        resourceBudget.configureSearch(searchExecutor);
    }

    // 刷新应用的界面资源配置。
    public void refreshScreenConfiguration() {
        // 为统一包设置匹配界面模式的资源配置。
        screenContext = ScreenMode.configure(getBaseContext());
        Init.set(screenContext);
    }

    // 返回当前界面模式的应用资源。
    @Override
    public Resources getResources() {
        Context context = screenContext;
        return context == null ? super.getResources() : context.getResources();
    }

    // 系统配置变化后刷新界面资源。
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // 刷新应用的界面资源配置。
        refreshScreenConfiguration();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Notify.createChannel();
        registerActivityLifecycleCallbacks(this);
    }

    @Override
    public PackageManager getPackageManager() {
        return hook != null ? hook : getBaseContext().getPackageManager();
    }

    @Override
    public String getPackageName() {
        return hook != null ? hook.getPackageName() : getBaseContext().getPackageName();
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        if (activity != activity()) this.activity = activity;
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        if (activity == activity()) this.activity = null;
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
    }

    public static App get() {
        return instance;
    }

    // 获取当前设备的搜索和图片资源预算。
    public static ResourceBudget resourceBudget() {
        return get().resourceBudget;
    }

    public static Gson gson() {
        return get().gson;
    }

    public static long time() {
        return get().time;
    }

    public static Activity activity() {
        return get().activity;
    }

    public static <T> Future<T> submit(Callable<T> task) {
        return get().executor.submit(task);
    }

    public static Future<?> submit(Runnable task) {
        return get().executor.submit(task);
    }

    public static Future<?> submitSearch(Runnable task) {
        return get().searchExecutor.submit(task);
    }

    public static void execute(Runnable runnable) {
        get().executor.execute(runnable);
    }

    public static void post(Runnable runnable) {
        get().handler.post(runnable);
    }

    public static void post(Runnable runnable, long delayMillis) {
        get().handler.removeCallbacks(runnable);
        if (delayMillis >= 0) get().handler.postDelayed(runnable, delayMillis);
    }

    public static void removeCallbacks(Runnable runnable) {
        get().handler.removeCallbacks(runnable);
    }

    public static void removeCallbacks(Runnable... runnable) {
        for (Runnable r : runnable) get().handler.removeCallbacks(r);
    }
}
