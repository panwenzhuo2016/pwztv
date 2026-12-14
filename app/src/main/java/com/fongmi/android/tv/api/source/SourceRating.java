package com.fongmi.android.tv.api.source;

import android.content.SharedPreferences;

import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.utils.FailureGuard;
import com.github.catvod.utils.Prefers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;

public final class SourceRating {
    private static final int MAX_SAMPLES = 50;
    private static final int PLAY_WEIGHT = 3;
    private static final Object LOCK = new Object();

    // 评分通过静态入口与设备本地数据交互。
    private SourceRating() {}

    // 用来源配置生成不含地址明文的评分标识。
    private static String prefix(Site site) {
        String identity = site.getKey() + "\n" + site.getApi() + "\n" + site.getJar();
        return "source_rating_v2_" + UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    // 使用独立命名空间区分直播订阅与线路。
    private static String liveKey(String kind, String identity) {
        return "live_rating_" + kind + "_" + UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    // 读取直播订阅或线路的播放成功率。
    private static int liveScore(String key) {
        int[] result = {-1};
        // 隔离可恢复异常并返回是否完成当前操作。
        FailureGuard.run("live.rating.read", () -> {
            synchronized (LOCK) {
                SharedPreferences prefs = Prefers.getPrefers();
                // 按搜索和播放样本计算平滑后的可信度。
                result[0] = estimate(prefs.getInt(key + "_ok", 0), prefs.getInt(key + "_bad", 0), 0, 0);
            }
        });
        return result[0];
    }

    // 保存直播订阅或线路的一次有效样本。
    private static void recordLive(String key, boolean success) {
        // 隔离可恢复异常并返回是否完成当前操作。
        FailureGuard.run("live.rating.write", () -> {
            synchronized (LOCK) {
                SharedPreferences prefs = Prefers.getPrefers();
                int ok = prefs.getInt(key + "_ok", 0), bad = prefs.getInt(key + "_bad", 0);
                if (ok + bad >= MAX_SAMPLES) { ok = (ok + 1) / 2; bad = (bad + 1) / 2; }
                if (success) ok++; else bad++;
                prefs.edit().putInt(key + "_ok", ok).putInt(key + "_bad", bad).apply();
            }
        });
    }

    // 读取直播订阅评分，未评分返回负数。
    public static int score(Live live) {
        if (live == null || live.getName().isEmpty()) return -1;
        // 使用独立命名空间区分直播订阅与线路。
        return liveScore(liveKey("source", live.getName() + "\n" + live.getUrl() + "\n" + live.getApi()));
    }

    // 记录直播订阅加载结果。
    public static void record(Live live, boolean success) {
        if (live == null || live.getName().isEmpty()) return;
        // 保存直播订阅或线路的一次有效样本。
        recordLive(liveKey("source", live.getName() + "\n" + live.getUrl() + "\n" + live.getApi()), success);
    }

    // 读取直播线路评分，忽略展示名称。
    public static int lineScore(String route) {
        if (route == null || route.isEmpty()) return -1;
        // 读取直播订阅或线路的播放成功率。
        return liveScore(liveKey("line", route.split("\\$", 2)[0]));
    }

    // 记录直播线路播放结果。
    public static void recordLine(String route, boolean success) {
        if (route == null || route.isEmpty()) return;
        // 保存直播订阅或线路的一次有效样本。
        recordLive(liveKey("line", route.split("\\$", 2)[0]), success);
    }

    // 为直播名称追加本机评分。
    public static String label(Live live) {
        if (live == null || live.getName().isEmpty()) return "";
        // 读取直播订阅评分，未评分返回负数。
        return label(live.getName(), score(live));
    }

    // 为线路名称追加本机评分。
    public static String lineLabel(String name, String route) {
        // 读取直播线路评分，忽略展示名称。
        return label(name, lineScore(route));
    }

    // 将分数格式化为统一的来源标签。
    private static String label(String name, int score) {
        return name + " [" + (score < 0 ? "--" : Integer.toString(score)) + "]";
    }

    // 按评分降序排列直播订阅且保留同分顺序。
    public static List<Live> orderLives(List<Live> lives) {
        List<Live> result = new ArrayList<>(lives);
        Map<Live, Integer> scores = new IdentityHashMap<>();
        // 读取直播订阅评分，未评分返回负数。
        for (Live live : result) scores.put(live, score(live));
        result.sort((left, right) -> Integer.compare(scores.get(right), scores.get(left)));
        return result;
    }

    // 按搜索和播放样本计算平滑后的可信度。
    static int estimate(int searchOk, int searchBad, int playOk, int playBad) {
        int successes = searchOk + PLAY_WEIGHT * playOk;
        int total = searchOk + searchBad + PLAY_WEIGHT * (playOk + playBad);
        return total == 0 ? -1 : (int) Math.round(100.0 * (successes + 1) / (total + 2));
    }

    // 读取来源的本机评分，未评分返回负数。
    public static int score(Site site) {
        if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) return -1;
        int[] result = {-1};
        // 隔离可恢复异常并返回是否完成当前操作。
        FailureGuard.run("source.rating.read", () -> {
            synchronized (LOCK) {
                // 用来源配置生成不含地址明文的评分标识。
                String key = prefix(site);
                SharedPreferences prefs = Prefers.getPrefers();
                // 按搜索和播放样本计算平滑后的可信度。
                result[0] = estimate(prefs.getInt(key + "_so", 0), prefs.getInt(key + "_sf", 0),
                        prefs.getInt(key + "_po", 0), prefs.getInt(key + "_pf", 0));
            }
        });
        return result[0];
    }

    // 在来源名称后显示本机样本评分。
    public static String label(Site site) {
        if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) return site == null ? "" : site.getName();
        // 读取来源的本机评分，未评分返回负数。
        int result = score(site);
        return site.getName() + " [" + (result < 0 ? "--" : String.format(Locale.ROOT, "%d", result)) + "]";
    }

    // 为历史来源名称追加当前可查到的评分。
    public static String label(String name, Site site) {
        if (name == null || name.isEmpty()) return "";
        // 读取来源的本机评分，未评分返回负数。
        return label(name, score(site));
    }

    // 按评分降序排列并保留同分来源原顺序。
    public static List<Site> order(List<Site> sites) {
        List<Site> ordered = new ArrayList<>(sites);
        Map<Site, Integer> scores = new IdentityHashMap<>();
        for (Site site : ordered) {
            // 读取来源的本机评分，未评分返回负数。
            scores.put(site, score(site));
        }
        ordered.sort((left, right) -> Integer.compare(scores.get(right), scores.get(left)));
        return ordered;
    }

    // 记录搜索或播放样本并限制历史权重。
    public static void record(Site site, boolean playback, boolean success) {
        if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) return;
        // 隔离可恢复异常并返回是否完成当前操作。
        FailureGuard.run("source.rating.write", () -> {
            synchronized (LOCK) {
                // 用来源配置生成不含地址明文的评分标识。
                String key = prefix(site) + (playback ? "_p" : "_s");
                SharedPreferences prefs = Prefers.getPrefers();
                int ok = prefs.getInt(key + "o", 0), bad = prefs.getInt(key + "f", 0);
                if (ok + bad >= MAX_SAMPLES) {
                    ok = (ok + 1) / 2;
                    bad = (bad + 1) / 2;
                }
                if (success) ok++; else bad++;
                prefs.edit().putInt(key + "o", ok).putInt(key + "f", bad).apply();
            }
        });
    }
}
