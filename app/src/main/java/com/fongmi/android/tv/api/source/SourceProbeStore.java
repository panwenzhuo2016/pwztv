package com.fongmi.android.tv.api.source;

import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Site;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.Map;
import java.util.TreeMap;

public final class SourceProbeStore {
    public static final int AVAILABLE = 1, NO_SEARCH = 2, EMPTY = 3, FAILED = 4, TIMEOUT = 5, MISMATCH = 6, UNVERIFIED = 7, MEDIA_FAILED = 8, UNSUPPORTED = 9, INCOMPLETE = 10;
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

    // 忽略插件校验版本并保留来源配置差异。
    public static String stableKey(Site site) {
        Map<String, String> headers = site.getHeader();
        // 按来源类型及配置生成独立检测标识。
        // 统一同一插件地址的版本标记。
        return key("vodstable", site.getKey() + "\n" + site.getApi() + "\n" + stableJar(site.getJar()) + "\n" + site.getConfiguredExt()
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

    // 忽略插件校验版本并保留直播配置差异。
    public static String stableKey(Live live, String name) {
        Map<String, String> headers = live.getHeaders();
        // 按来源类型及配置生成独立检测标识。
        // 统一同一插件地址的版本标记。
        return key("livestable", name + "\n" + live.getUrl() + "\n" + live.getApi() + "\n" + live.getExt()
                + "\n" + stableJar(live.getJar()) + "\n" + (headers == null ? "" : new TreeMap<>(headers)));
    }

    // 统一同一插件地址的版本标记。
    private static String stableJar(String jar) {
        if (jar == null) return "null";
        int marker = jar.indexOf(";md5;");
        String address = marker < 0 ? jar : jar.substring(0, marker);
        String canonical = "https://raw.githubusercontent.com/qist/tvbox/refs/heads/master/";
        return address.startsWith(canonical) ? "https://raw.githubusercontent.com/qist/tvbox/master/" + address.substring(canonical.length()) : address;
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
}
