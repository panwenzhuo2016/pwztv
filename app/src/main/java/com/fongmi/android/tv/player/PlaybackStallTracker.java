package com.fongmi.android.tv.player;

import androidx.media3.common.Player;

import java.util.function.LongSupplier;

public final class PlaybackStallTracker {
    public static final long WINDOW_MS = 60_000;
    private final LongSupplier clock;
    private long readySince = -1;
    private boolean stable;

    public enum Decision { NONE, STABLE }

    // 使用单调时钟统计连续稳定播放时间。
    public PlaybackStallTracker(LongSupplier clock) {
        this.clock = clock;
    }

    // 连续稳定播放一分钟后仅通知一次。
    public Decision update(int state, boolean eligible) {
        if (!eligible || (state != Player.STATE_READY && state != Player.STATE_BUFFERING)) {
            // 新媒体或用户操作后清除稳定计时。
            reset();
            return Decision.NONE;
        }
        long now = clock.getAsLong();
        if (state == Player.STATE_BUFFERING) {
            readySince = -1;
            stable = false;
        } else {
            if (readySince < 0) readySince = now;
            if (!stable && now - readySince >= WINDOW_MS) {
                stable = true;
                return Decision.STABLE;
            }
        }
        return Decision.NONE;
    }

    // 新媒体或用户操作后清除稳定计时。
    public void reset() {
        readySince = -1;
        stable = false;
    }
}
