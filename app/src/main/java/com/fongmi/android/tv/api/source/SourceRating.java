package com.fongmi.android.tv.api.source;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.utils.ResUtil;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

public final class SourceRating {
    private SourceRating() {}

    // 读取随包点播评分，未评分返回负数。
    public static int score(Site site) {
        if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) return -1;
        // 读取随包实测结果。
        // 查询实测评分，未知配置返回负数。
        // 查找原始点播配置及插件版本兼容评分。
        return SourceBaseline.get().score(SourceBaseline.get().vodKey(site));
    }

    // 读取随包直播订阅评分，未评分返回负数。
    public static int score(Live live) {
        if (live == null || live.getName().isEmpty()) return -1;
        // 读取随包实测结果。
        // 查询实测评分，未知配置返回负数。
        // 兼容繁简转换后的直播评分标识。
        return SourceBaseline.get().score(SourceBaseline.get().liveKey(live));
    }

    // 读取随包直播线路评分，未评分返回负数。
    public static int lineScore(String route) {
        if (route == null || route.isEmpty()) return -1;
        // 读取随包实测结果。
        // 查询实测评分，未知配置返回负数。
        // 根据播放地址定位线路检测记录。
        return SourceBaseline.get().score(SourceProbeStore.lineKey(route));
    }

    // 为点播名称追加随包评分。
    public static String label(Site site) {
        if (site == null) return "";
        if (site.getKey().isEmpty() || "all".equals(site.getKey())) return site.getName();
        // 查找原始点播配置及插件版本兼容评分。
        // 展示实测状态和评分。
        return label(site.getName(), SourceBaseline.get().vodKey(site));
    }

    // 为历史来源名称追加随包评分。
    public static String label(String name, Site site) {
        if (name == null || name.isEmpty()) return "";
        if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) return name + " [--]";
        // 查找原始点播配置及插件版本兼容评分。
        // 展示实测状态和评分。
        return label(name, SourceBaseline.get().vodKey(site));
    }

    // 为直播名称追加随包评分。
    public static String label(Live live) {
        if (live == null || live.getName().isEmpty()) return "";
        // 读取随包实测结果。
        // 兼容繁简转换后的直播评分标识。
        // 展示实测状态和评分。
        return label(live.getName(), SourceBaseline.get().liveKey(live));
    }

    // 为线路名称追加随包评分。
    public static String lineLabel(String name, String route) {
        // 根据播放地址定位线路检测记录。
        // 展示实测状态和评分。
        return label(name, SourceProbeStore.lineKey(route));
    }

    // 展示实测状态和评分。
    private static String label(String name, String key) {
        // 读取随包实测结果。
        // 查询实测结果，未知配置返回空。
        SourceBaseline.Entry entry = SourceBaseline.get().find(key);
        if (entry == null) return name + " [--]";
        String score = entry.score < 0 ? "" : Integer.toString(entry.score);
        int resource = switch (entry.status) {
            case SourceProbeStore.NO_SEARCH -> R.string.source_probe_no_search;
            case SourceProbeStore.EMPTY -> R.string.source_probe_empty;
            case SourceProbeStore.FAILED -> R.string.source_probe_failed;
            case SourceProbeStore.TIMEOUT -> R.string.source_probe_timeout;
            case SourceProbeStore.MISMATCH -> R.string.source_probe_mismatch;
            case SourceProbeStore.UNVERIFIED -> R.string.source_probe_unverified;
            case SourceProbeStore.MEDIA_FAILED -> R.string.source_probe_media_failed;
            case SourceProbeStore.UNSUPPORTED -> R.string.source_probe_unsupported;
            case SourceProbeStore.INCOMPLETE -> R.string.source_probe_incomplete;
            default -> 0;
        };
        if (resource != 0) score += (score.isEmpty() ? "" : " ") + ResUtil.getString(resource);
        return name + " [" + (score.isEmpty() ? "--" : score) + "]";
    }

    // 按评分降序排列并保留同分来源原顺序。
    public static List<Site> order(List<Site> sites) {
        // 每个来源取一次分并稳定降序排列。
        return ranked(sites, SourceRating::score);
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
}
