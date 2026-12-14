package com.fongmi.android.tv.api.source;

import android.content.SharedPreferences;

import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.FailureGuard;
import com.github.catvod.utils.Prefers;

import java.nio.charset.StandardCharsets;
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

    // 按搜索和播放样本计算平滑后的可信度。
    static int estimate(int searchOk, int searchBad, int playOk, int playBad) {
        int successes = searchOk + PLAY_WEIGHT * playOk;
        int total = searchOk + searchBad + PLAY_WEIGHT * (playOk + playBad);
        return total == 0 ? -1 : (int) Math.round(100.0 * (successes + 1) / (total + 2));
    }

    // 在来源名称后显示本机样本评分。
    public static String label(Site site) {
        if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) return site == null ? "" : site.getName();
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
        return site.getName() + " [" + (result[0] < 0 ? "--" : String.format(Locale.ROOT, "%d", result[0])) + "]";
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
