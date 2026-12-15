package com.fongmi.android.tv.api.source;

import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Site;
import com.github.catvod.utils.Prefers;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.Set;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class SourceProbeStore {
    public static final int AVAILABLE = 1, NO_SEARCH = 2, EMPTY = 3, FAILED = 4, TIMEOUT = 5, MISMATCH = 6, UNVERIFIED = 7, MEDIA_FAILED = 8, UNSUPPORTED = 9, INCOMPLETE = 10;
    private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger VERSION = new AtomicInteger();

    private SourceProbeStore() {}

    // 按来源类型及配置生成独立检测标识。
    public static String key(String type, String identity) {
        return "source_probe_v2_" + type + "_" + UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    // 根据点播配置定位检测记录。
    public static String key(Site site) {
        // 根据指定扩展内容定位点播检测记录。
        return key(site, site.getExt());
    }

    // 根据指定扩展内容定位点播检测记录。
    public static String key(Site site, String ext) {
        Map<String, String> headers = site.getHeader();
        // 按来源类型及配置生成独立检测标识。
        return key("vod", site.getKey() + "\n" + site.getApi() + "\n" + site.getJar() + "\n" + ext
                + "\n" + (headers == null ? "" : new TreeMap<>(headers)));
    }

    // 根据直播配置定位检测记录。
    public static String key(Live live) {
        // 根据指定名称和直播配置定位检测记录。
        return key(live, live.getName());
    }

    // 根据指定名称和直播配置定位检测记录。
    public static String key(Live live, String name) {
        Map<String, String> headers = live.getHeaders();
        // 按来源类型及配置生成独立检测标识。
        return key("live", name + "\n" + live.getUrl() + "\n" + live.getApi() + "\n" + live.getExt()
                + "\n" + live.getJar() + "\n" + (headers == null ? "" : new TreeMap<>(headers)));
    }

    // 提取线路地址并忽略展示名称。
    static String address(String route) {
        if (route == null) return "";
        int end = route.indexOf('$');
        return end < 0 ? route : route.substring(0, end);
    }

    // 根据播放地址定位线路检测记录。
    public static String lineKey(String route) {
        // 按来源类型及配置生成独立检测标识。
        // 提取线路地址并忽略展示名称。
        return key("line", address(route));
    }

    // 读取检测分数，未检测返回负数。
    public static int score(String key) {
        return Prefers.getPrefers().getInt(key + "_score", -1);
    }

    // 防止同一来源重复安排检测。
    public static boolean enqueue(String key) {
        boolean added = PENDING.add(key);
        if (added) VERSION.incrementAndGet();
        return added;
    }

    // 查询来源是否等待或正在检测。
    public static boolean pending(String key) { return PENDING.contains(key); }

    // 清除来源的检测中标记。
    public static void complete(String key) {
        if (PENDING.remove(key)) VERSION.incrementAndGet();
    }

    // 获取检测状态变化的版本号。
    public static int version() { return VERSION.get(); }

    // 获取尚未完成的来源总数。
    public static int remaining() { return PENDING.size(); }

    // 读取检测状态。
    public static int status(String key) {
        return Prefers.getPrefers().getInt(key + "_status", 0);
    }

    // 读取脱敏后的失败原因。
    public static String reason(String key) {
        return Prefers.getPrefers().getString(key + "_reason", "");
    }

    // 保存单个来源或线路的检测结果。
    public static void save(String key, int score, int status, String reason) {
        Prefers.getPrefers().edit().putInt(key + "_score", score).putInt(key + "_status", status)
                .putString(key + "_reason", reason == null ? "" : reason).apply();
    }
}
