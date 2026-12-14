package com.fongmi.android.tv.api.source;

import android.content.SharedPreferences;

import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.utils.FailureGuard;
import com.fongmi.android.tv.utils.ResUtil;
import com.github.catvod.utils.Prefers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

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
                // 按样本上限更新成功和失败次数。
                recordSample(prefs, key + "_ok", key + "_bad", success);
            }
        });
    }

    // 读取直播订阅评分，未评分返回负数。
    public static int score(Live live) {
        if (live == null || live.getName().isEmpty()) return -1;
        // 复用检测标识读取当前评分。
        return score(live, SourceProbeStore.key(live));
    }

    // 复用检测标识读取当前评分。
    private static int score(Live live, String probeKey) {
        // 排除待检测、不完整及不支持的来源。
        if (unrated(probeKey)) return -1;
        // 使用独立命名空间区分直播订阅与线路。
        int observed = liveScore(liveKey("source", live.getName() + "\n" + live.getUrl() + "\n" + live.getApi()));
        // 组合检测分和实际使用分。
        return combined(SourceProbeStore.score(probeKey), observed);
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
        // 提取线路地址并忽略展示名称。
        int observed = liveScore(liveKey("line", SourceProbeStore.address(route)));
        // 组合检测分和实际使用分。
        return combined(SourceProbeStore.score(SourceProbeStore.lineKey(route)), observed);
    }

    // 记录直播线路播放结果。
    public static void recordLine(String route, boolean success) {
        if (route == null || route.isEmpty()) return;
        // 提取线路地址并忽略展示名称。
        recordLive(liveKey("line", SourceProbeStore.address(route)), success);
    }

    // 为直播名称追加本机评分。
    public static String label(Live live) {
        if (live == null || live.getName().isEmpty()) return "";
        // 根据直播配置定位检测记录。
        String key = SourceProbeStore.key(live);
        // 复用检测标识读取当前评分。
        return probeLabel(live.getName(), key, score(live, key));
    }

    // 为线路名称追加本机评分。
    public static String lineLabel(String name, String route) {
        // 读取直播线路评分，忽略展示名称。
        return probeLabel(name, SourceProbeStore.lineKey(route), lineScore(route));
    }

    // 将分数格式化为统一的来源标签。
    private static String label(String name, int score) {
        return name + " [" + (score < 0 ? "--" : Integer.toString(score)) + "]";
    }

    // 排除待检测、不完整及不支持的来源。
    private static boolean unrated(String key) {
        if (SourceProbeStore.pending(key)) return true;
        int status = SourceProbeStore.status(key);
        return status == SourceProbeStore.INCOMPLETE || status == SourceProbeStore.UNSUPPORTED;
    }

    // 组合检测分和实际使用分。
    private static int combined(int baseline, int observed) {
        if (baseline < 0) return observed;
        return observed < 0 ? baseline : Math.round((baseline * 3 + observed) / 4.0f);
    }

    // 展示来源检测状态和当前评分。
    private static String probeLabel(String name, String key, int score) {
        // 查询来源是否等待或正在检测。
        if (SourceProbeStore.pending(key)) return name + " [" + ResUtil.getString(R.string.source_probe_running) + "]";
        // 读取检测状态。
        int status = SourceProbeStore.status(key);
        // 将分数格式化为统一的来源标签。
        if (status == 0 || status == SourceProbeStore.AVAILABLE) return label(name, score);
        int resource = switch (status) {
            case SourceProbeStore.NO_SEARCH -> R.string.source_probe_no_search;
            case SourceProbeStore.EMPTY -> R.string.source_probe_empty;
            case SourceProbeStore.TIMEOUT -> R.string.source_probe_timeout;
            case SourceProbeStore.MISMATCH -> R.string.source_probe_mismatch;
            case SourceProbeStore.UNVERIFIED -> R.string.source_probe_unverified;
            case SourceProbeStore.MEDIA_FAILED -> R.string.source_probe_media_failed;
            case SourceProbeStore.UNSUPPORTED -> R.string.source_probe_unsupported;
            case SourceProbeStore.INCOMPLETE -> R.string.source_probe_incomplete;
            default -> R.string.source_probe_failed;
        };
        // 读取脱敏后的失败原因。
        String reason = status == SourceProbeStore.FAILED || status == SourceProbeStore.INCOMPLETE ? SourceProbeStore.reason(key) : "";
        // 将检测异常转换成可读原因。
        String detail = reasonLabel(reason);
        return name + " [" + (score < 0 ? "" : score + " ") + ResUtil.getString(resource) + (detail.isEmpty() ? "" : ": " + detail) + "]";
    }

    // 将检测异常转换成可读原因。
    private static String reasonLabel(String reason) {
        if (reason == null || reason.isEmpty()) return "";
        if (reason.matches("HTTP [0-9]{3}")) return reason;
        int resource;
        if (reason.contains("Json") || reason.contains("IllegalArgument")) resource = R.string.source_probe_reason_response;
        else if (reason.contains("UnknownHost")) resource = R.string.source_probe_reason_dns;
        else if (reason.contains("SSL") || reason.contains("Certificate")) resource = R.string.source_probe_reason_certificate;
        else if (reason.contains("IOException") || reason.contains("Connect")) resource = R.string.source_probe_reason_network;
        else if (reason.contains("Process") || reason.contains("Bind")) resource = R.string.source_probe_reason_process;
        else return "";
        return ResUtil.getString(resource);
    }

    // 按评分降序排列直播订阅且保留同分顺序。
    public static List<Live> orderLives(List<Live> lives) {
        // 每个来源取一次分并稳定降序排列。
        return ranked(lives, SourceRating::score);
    }

    // 每个来源取一次分并稳定降序排列。
    private static <T> List<T> ranked(List<T> items, ToIntFunction<T> score) {
        List<T> result = new ArrayList<>(items);
        Map<T, Integer> scores = new IdentityHashMap<>(items.size());
        for (T item : result) scores.put(item, score.applyAsInt(item));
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
        // 复用检测标识读取当前评分。
        return score(site, SourceProbeStore.key(site));
    }

    // 复用检测标识读取当前评分。
    private static int score(Site site, String probeKey) {
        // 排除待检测、不完整及不支持的来源。
        if (unrated(probeKey)) return -1;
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
        // 组合检测分和实际使用分。
        return combined(SourceProbeStore.score(probeKey), result[0]);
    }

    // 在来源名称后显示本机样本评分。
    public static String label(Site site) {
        if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) return site == null ? "" : site.getName();
        // 根据点播配置定位检测记录。
        String key = SourceProbeStore.key(site);
        // 复用检测标识读取当前评分。
        return probeLabel(site.getName(), key, score(site, key));
    }

    // 为历史来源名称追加当前可查到的评分。
    public static String label(String name, Site site) {
        if (name == null || name.isEmpty()) return "";
        // 读取来源的本机评分，未评分返回负数。
        if (site == null || site.getKey().isEmpty()) return label(name, -1);
        // 根据点播配置定位检测记录。
        String key = SourceProbeStore.key(site);
        // 复用检测标识读取当前评分。
        return probeLabel(name, key, "all".equals(site.getKey()) ? -1 : score(site, key));
    }

    // 按评分降序排列并保留同分来源原顺序。
    public static List<Site> order(List<Site> sites) {
        // 每个来源取一次分并稳定降序排列。
        return ranked(sites, SourceRating::score);
    }

    // 记录搜索或播放样本并限制历史权重。
    public static void record(Site site, boolean playback, boolean success) {
        if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) return;
        // 隔离可恢复异常并返回是否完成当前操作。
        FailureGuard.run("source.rating.write", () -> {
            synchronized (LOCK) {
                // 用来源配置生成不含地址明文的评分标识。
                String key = prefix(site) + (playback ? "_p" : "_s");
                // 按样本上限更新成功和失败次数。
                recordSample(Prefers.getPrefers(), key + "o", key + "f", success);
            }
        });
    }

    // 按样本上限更新成功和失败次数。
    private static void recordSample(SharedPreferences prefs, String okKey, String badKey, boolean success) {
        int ok = prefs.getInt(okKey, 0), bad = prefs.getInt(badKey, 0);
        if (ok + bad >= MAX_SAMPLES) {
            ok = (ok + 1) / 2;
            bad = (bad + 1) / 2;
        }
        if (success) ok++; else bad++;
        prefs.edit().putInt(okKey, ok).putInt(badKey, bad).apply();
    }
}
