package com.fongmi.android.tv.player;

import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** 仅统计解析和缓冲时长，不持有影片信息。 */
public final class PlaybackMetrics {
    private final LongSupplier clock;
    private final Consumer<String> reporter;
    private long session = -1, started, buffering = -1, totalBuffer, parsing = -1;
    private int count;
    private boolean ready, seeking;

    // 注入单调时钟和本地摘要输出。
    public PlaybackMetrics(LongSupplier clock, Consumer<String> reporter) {
        this.clock = clock;
        this.reporter = reporter;
    }

    // 记录解析任务开始的单调时间。
    public void parseStart() {
        parsing = clock.getAsLong();
    }

    // 汇总解析耗时与完成状态。
    public void parseFinish(boolean success) {
        if (parsing < 0) return;
        long elapsed = Math.max(0, clock.getAsLong() - parsing);
        reporter.accept("session=" + parsing + " stage=parse duration_ms=" + elapsed + " success=" + (success ? 1 : 0));
        parsing = -1;
    }

    // 开始统计新播放目标的起播与缓冲。
    public void begin() {
        // 输出并结束上一轮播放统计。
        finish();
        session = started = clock.getAsLong();
        buffering = -1;
        totalBuffer = 0;
        count = 0;
        ready = false;
        seeking = false;
    }

    // 区分首帧等待和播放中的缓冲。
    public void state(boolean isBuffering, boolean isReady, boolean playWhenReady) {
        if (session < 0) return;
        long now = clock.getAsLong();
        if (!playWhenReady) {
            buffering = -1;
            return;
        }
        if (isBuffering && ready && !seeking && buffering < 0) {
            buffering = now;
            count++;
            reporter.accept("session=" + session + " stage=buffer count=" + count + " pending=1");
        } else if (isReady) {
            if (!ready) {
                ready = true;
                reporter.accept("session=" + session + " stage=media startup_ms=" + Math.max(0, now - started));
            }
            if (buffering >= 0) {
                long duration = Math.max(0, now - buffering);
                totalBuffer += duration;
                buffering = -1;
                reporter.accept("session=" + session + " stage=buffer count=" + count + " duration_ms=" + duration + " total_ms=" + totalBuffer);
            }
            seeking = false;
        }
    }

    // 拖动时排除人为触发的缓冲。
    public void seek() {
        buffering = -1;
        seeking = true;
    }

    // 输出并结束上一轮播放统计。
    public void finish() {
        if (session < 0) return;
        long now = clock.getAsLong();
        long pending = buffering < 0 ? 0 : Math.max(0, now - buffering);
        reporter.accept("session=" + session + " stage=end elapsed_ms=" + Math.max(0, now - started)
                + " ready=" + (ready ? 1 : 0) + " buffers=" + count + " buffer_ms=" + (totalBuffer + pending));
        session = -1;
        buffering = -1;
    }
}
