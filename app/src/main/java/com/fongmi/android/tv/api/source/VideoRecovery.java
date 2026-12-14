package com.fongmi.android.tv.api.source;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;

import java.util.ArrayList;
import java.util.List;

public final class VideoRecovery {
    // 保存有效播放进度且忽略新线路未加载时的零值。
    public static void remember(VideoFallback fallback, History history, long position, long duration, boolean single) {
        if (position >= 0 && duration > 0) history.setPosition(position);
        // 保存换站前集数与内存播放进度。
        fallback.remember(history.getVodRemarks(), history.getPosition(), single);
    }

    // 查找换站后相同集数并保留原播放进度。
    public static boolean resume(VideoFallback fallback, Vod vod, History history) {
        // 判断是否存在待续播的集数。
        if (!fallback.hasResume()) return true;
        // 按片名与已知年份校验候选影片。
        if (!fallback.matches(vod.getName(), vod.getYear())) return false;
        for (Flag flag : vod.getFlags()) for (Episode episode : flag.getEpisodes()) {
            // 按集名或相同数字匹配续播集数。
            if (!fallback.matchesEpisode(episode.getName(), flag.getEpisodes().size() == 1)) continue;
            history.setVodFlag(flag.getFlag());
            history.setVodRemarks(episode.getName());
            history.setEpisodeUrl(episode.getUrl());
            // 获取换站前的内存播放进度。
            history.setPosition(fallback.position());
            return true;
        }
        return false;
    }

    // 按当前换站模式筛选可搜索来源。
    public static List<Site> candidates(List<Site> sites, boolean auto, VideoFallback fallback) {
        List<Site> result = new ArrayList<>();
        for (Site site : sites) {
            if (auto && site.getChangeable() == 2) continue;
            if (auto && !fallback.isRetrying() && !SourceHealth.get().available("vod:" + site.getKey())) continue;
            if (site.isSearchable()) result.add(site);
        }
        return result;
    }
}
