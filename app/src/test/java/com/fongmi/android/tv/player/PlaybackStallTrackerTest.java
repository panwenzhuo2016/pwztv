package com.fongmi.android.tv.player;

import androidx.media3.common.Player;
import org.junit.Test;
import java.util.concurrent.atomic.AtomicLong;
import static com.fongmi.android.tv.player.PlaybackStallTracker.Decision.*;
import static org.junit.Assert.*;

public class PlaybackStallTrackerTest {
    private final AtomicLong clock = new AtomicLong();
    // 使用单调时钟统计连续稳定播放时间。
    private final PlaybackStallTracker tracker = new PlaybackStallTracker(clock::get);

    // 推进时间并观察稳定播放通知。
    private PlaybackStallTracker.Decision sample(long time, int state, boolean eligible) {
        clock.set(time);
        // 连续稳定播放一分钟后仅通知一次。
        return tracker.update(state, eligible);
    }

    // 反复卡顿和长时间缓冲均不产生换源决定。
    @Test public void bufferingNeverRequestsSourceChange() {
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(0, Player.STATE_READY, true));
        for (int i = 1; i <= 3; i++) {
            // 推进时间并观察稳定播放通知。
            assertEquals(NONE, sample(i * 5000L, Player.STATE_BUFFERING, true));
            // 推进时间并观察稳定播放通知。
            assertEquals(NONE, sample(i * 5000L + 2000, Player.STATE_BUFFERING, true));
            // 推进时间并观察稳定播放通知。
            assertEquals(NONE, sample(i * 5000L + 3000, Player.STATE_READY, true));
        }
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(20_000, Player.STATE_BUFFERING, true));
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(180_000, Player.STATE_BUFFERING, true));
    }

    // 反查卡顿或暂停后须重新连续播放一分钟。
    @Test public void reportsOnlyContinuousStablePlayback() {
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(0, Player.STATE_READY, true));
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(59_000, Player.STATE_BUFFERING, true));
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(60_000, Player.STATE_READY, true));
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(119_999, Player.STATE_READY, true));
        // 推进时间并观察稳定播放通知。
        assertEquals(STABLE, sample(120_000, Player.STATE_READY, true));
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(121_000, Player.STATE_READY, true));
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(122_000, Player.STATE_READY, false));
        // 推进时间并观察稳定播放通知。
        assertEquals(NONE, sample(123_000, Player.STATE_READY, true));
        // 推进时间并观察稳定播放通知。
        assertEquals(STABLE, sample(183_000, Player.STATE_READY, true));
    }
}
