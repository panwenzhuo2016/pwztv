package com.fongmi.android.tv.player;

import android.os.SystemClock;

import androidx.media3.common.Player;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.utils.FailureGuard;

import java.util.function.Supplier;

public final class PlaybackWatchdog {
    private static final long CHECK_INTERVAL_MS = 1000;
    private final Supplier<? extends Player> player;
    private final Runnable stable, tick;
    // 使用单调时钟统计连续稳定播放时间。
    private final PlaybackStallTracker tracker = new PlaybackStallTracker(SystemClock::elapsedRealtime);
    private PlaybackMode mode = PlaybackMode.DEFAULT;

    // 复用播放器回调发送稳定播放通知。
    public PlaybackWatchdog(Supplier<? extends Player> player, Runnable stable) {
        this.player = player;
        this.stable = stable;
        // 检查稳定播放且失败时停止观察。
        tick = this::check;
    }

    // 按播放场景观察稳定播放状态。
    public void configure(PlaybackMode mode) {
        if (this.mode != mode) {
            // 停止观察并排除拖动进度及切集引起的缓冲。
            reset();
        }
        this.mode = mode;
        // 状态变化时启动唯一的主线程观察任务。
        changed();
    }

    // 获取当前缓冲与卡顿监测的播放场景。
    public PlaybackMode mode() {
        return mode;
    }

    // 状态变化时启动唯一的主线程观察任务。
    public void changed() {
        if (mode == PlaybackMode.DEFAULT) return;
        App.post(tick, 0);
    }

    // 检查稳定播放且失败时停止观察。
    private void check() {
        // 隔离可恢复异常并返回是否完成当前操作。
        if (!FailureGuard.run("playback.bufferWatchdog", () -> {
            Player current = player.get();
            if (current == null) return;
            int state = current.getPlaybackState();
            boolean eligible = current.getPlayWhenReady() && (mode == PlaybackMode.LIVE || !current.isCurrentMediaItemLive())
                    && (state != Player.STATE_READY || current.isPlaying());
            // 连续稳定播放一分钟后仅通知一次。
            PlaybackStallTracker.Decision decision = tracker.update(state, eligible);
            if (decision == PlaybackStallTracker.Decision.STABLE) stable.run();
            if (eligible && (state == Player.STATE_READY || state == Player.STATE_BUFFERING)) App.post(tick, CHECK_INTERVAL_MS);
        })) {
            // 停止观察并排除拖动进度及切集引起的缓冲。
            reset();
        }
    }

    // 停止观察并排除拖动进度及切集引起的缓冲。
    public void reset() {
        App.removeCallbacks(tick);
        // 新媒体或用户操作后清除稳定计时。
        tracker.reset();
    }
}
