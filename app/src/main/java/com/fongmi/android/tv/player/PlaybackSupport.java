package com.fongmi.android.tv.player;

import android.content.Context;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.event.ErrorEvent;
import com.fongmi.android.tv.api.source.LiveLineStore;
import com.fongmi.android.tv.api.source.SourceHealth;
import com.fongmi.android.tv.bean.Channel;

import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

public final class PlaybackSupport {
    private static final Set<String> REMOVED_KEYS = Set.of("贱贱", "新6v");
    private static final Set<String> REMOVED_APIS = Set.of("csp_jpj", "csp_jpjguard", "csp_sixv", "csp_sixvguard");
    private static final Pattern P2P_SCHEME = Pattern.compile("^(magnet|thunder|ed2k|jianpian|tvbox-xg|xg|xgplay|ftp):", Pattern.CASE_INSENSITIVE);
    private static final Pattern TORRENT = Pattern.compile("^[^?#;|]+\\.torrent(?:[?#;|].*)?$", Pattern.CASE_INSENSITIVE);

    // 过滤依赖已移除引擎的已知片源。
    public static boolean removedSite(String key, String api) {
        return key != null && REMOVED_KEYS.contains(key.trim().toLowerCase(Locale.ROOT))
                || api != null && REMOVED_APIS.contains(api.trim().toLowerCase(Locale.ROOT));
    }

    // 识别已移除的下载与P2P播放地址。
    public static boolean removedUrl(String url) {
        if (url == null) return false;
        String value = url.trim();
        return P2P_SCHEME.matcher(value).find() || TORRENT.matcher(value).matches();
    }

    // 清除失效轨道并区分超时与其他错误。
    public static boolean reportFailure(Context context, Players players, ErrorEvent event,
                                        Runnable progress, BiConsumer<String, Throwable> showError) {
        Track.delete(players.getUrl());
        Throwable error = event.getError();
        boolean timeout = event.getType() == ErrorEvent.Type.TIMEOUT || context.getString(R.string.error_play_timeout).equals(event.getMsg());
        if (timeout) progress.run();
        else showError.accept(event.getMsg(), error);
        return timeout;
    }

    // 重置失败的播放并按原时机恢复。
    public static void recover(Players players, PlaybackRetry retry, boolean timeout, Runnable startFlow) {
        players.resetTrack();
        players.reset();
        players.stop();
        if (timeout || !retry.active()) retry.schedule(startFlow);
        else startFlow.run();
    }

    // 记录失败线路并选择本轮剩余的最佳线路。
    public static int nextAfterFailure(Channel channel, Set<String> failed) {
        String current = channel.getCurrent();
        SourceHealth.get().fail(current);
        failed.add(current);
        return LiveLineStore.get().best(channel.getUrls(), channel.getLine(), url -> !failed.contains(url));
    }
}
