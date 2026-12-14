package com.fongmi.android.tv.player;

import android.os.SystemClock;
import androidx.media3.common.Player;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.event.ErrorEvent;
import org.junit.Test;
import org.mockito.MockedStatic;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class PlaybackWatchdogTest {
    // 直播及点播长卡或多次卡顿时不发超时也不停播。
    @Test public void bufferingDoesNotStopOrTriggerRecovery() {
        for (PlaybackMode mode : new PlaybackMode[]{PlaybackMode.VOD, PlaybackMode.LIVE}) {
            for (boolean liveMetadata : new boolean[]{false, true}) {
                if (mode == PlaybackMode.VOD && liveMetadata) continue;
                // 创建可控的播放器和观察任务。
                try (Fixture fixture = new Fixture(mode, liveMetadata)) {
                    // 推进状态并执行唯一观察任务。
                    fixture.sample(0, Player.STATE_READY);
                    for (int i = 1; i <= 3; i++) {
                        // 推进状态并执行唯一观察任务。
                        fixture.sample(i * 5000L, Player.STATE_BUFFERING);
                        // 推进状态并执行唯一观察任务。
                        fixture.sample(i * 5000L + 2000, Player.STATE_BUFFERING);
                        // 推进状态并执行唯一观察任务。
                        fixture.sample(i * 5000L + 3000, Player.STATE_READY);
                    }
                    // 推进状态并执行唯一观察任务。
                    fixture.sample(20_000, Player.STATE_BUFFERING);
                    // 推进状态并执行唯一观察任务。
                    fixture.sample(180_000, Player.STATE_BUFFERING);
                    fixture.errors.verifyNoInteractions();
                    verify(fixture.player, never()).stop();
                    verifyNoInteractions(fixture.stable);
                    assertEquals(1, fixture.pending.size());
                    // 推进状态并执行唯一观察任务。
                    fixture.sample(181_000, Player.STATE_READY);
                    // 推进状态并执行唯一观察任务。
                    fixture.sample(241_000, Player.STATE_READY);
                    verify(fixture.stable, times(1)).run();
                }
            }
        }
    }

    // 暂停与换台后清空计时且恢复稳定通知。
    @Test public void pauseAndResetRestartStableTimer() {
        // 创建可控的播放器和观察任务。
        try (Fixture fixture = new Fixture(PlaybackMode.LIVE, true)) {
            // 推进状态并执行唯一观察任务。
            fixture.sample(0, Player.STATE_READY);
            when(fixture.player.getPlayWhenReady()).thenReturn(false);
            // 推进状态并执行唯一观察任务。
            fixture.sample(30_000, Player.STATE_READY);
            assertTrue(fixture.pending.isEmpty());
            when(fixture.player.getPlayWhenReady()).thenReturn(true);
            // 推进状态并执行唯一观察任务。
            fixture.sample(31_000, Player.STATE_READY);
            // 停止观察并排除拖动进度及切集引起的缓冲。
            fixture.watchdog.reset();
            // 推进状态并执行唯一观察任务。
            fixture.sample(60_000, Player.STATE_READY);
            // 推进状态并执行唯一观察任务。
            fixture.sample(119_999, Player.STATE_READY);
            verifyNoInteractions(fixture.stable);
            // 推进状态并执行唯一观察任务。
            fixture.sample(120_000, Player.STATE_READY);
            verify(fixture.stable, times(1)).run();
            fixture.errors.verifyNoInteractions();
        }
    }

    private static final class Fixture implements AutoCloseable {
        final AtomicLong clock = new AtomicLong();
        final Map<Runnable, Long> pending = new LinkedHashMap<>();
        final Player player = mock(Player.class);
        final Runnable stable = mock(Runnable.class);
        final MockedStatic<App> app = mockStatic(App.class);
        final MockedStatic<SystemClock> time = mockStatic(SystemClock.class);
        final MockedStatic<ErrorEvent> errors = mockStatic(ErrorEvent.class);
        final PlaybackWatchdog watchdog;

        // 创建可控的播放器和观察任务。
        Fixture(PlaybackMode mode, boolean liveMetadata) {
            when(player.getPlayWhenReady()).thenReturn(true);
            when(player.isPlaying()).thenReturn(true);
            when(player.isCurrentMediaItemLive()).thenReturn(liveMetadata);
            time.when(SystemClock::elapsedRealtime).thenAnswer(call -> clock.get());
            app.when(() -> App.post(any(Runnable.class), anyLong())).thenAnswer(call -> {
                pending.put(call.getArgument(0), call.getArgument(1));
                return null;
            });
            app.when(() -> App.removeCallbacks(any(Runnable.class))).thenAnswer(call -> {
                pending.remove(call.<Runnable>getArgument(0));
                return null;
            });
            // 复用播放器回调发送稳定播放通知。
            watchdog = new PlaybackWatchdog(() -> player, stable);
            // 按播放场景观察稳定播放状态。
            watchdog.configure(mode);
        }

        // 推进状态并执行唯一观察任务。
        void sample(long now, int state) {
            clock.set(now);
            when(player.getPlaybackState()).thenReturn(state);
            // 状态变化时启动唯一的主线程观察任务。
            watchdog.changed();
            assertEquals(1, pending.size());
            Runnable task = pending.keySet().iterator().next();
            pending.remove(task);
            task.run();
        }

        // 关闭静态替身并确保不遗留观察任务。
        @Override public void close() {
            // 停止观察并排除拖动进度及切集引起的缓冲。
            watchdog.reset();
            errors.close();
            time.close();
            app.close();
            assertTrue(pending.isEmpty());
        }
    }
}
