package com.fongmi.android.tv.player;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

public class PlaybackMetricsTest {
    // 反查解析、首帧和真实缓冲各自耗时。
    @Test public void separatesStartupRebufferPauseAndSeek() {
        AtomicLong now = new AtomicLong(1000);
        List<String> events = new ArrayList<>();
        // 注入单调时钟和本地摘要输出。
        PlaybackMetrics metrics = new PlaybackMetrics(now::get, events::add);
        // 记录解析任务开始的单调时间。
        metrics.parseStart();
        now.addAndGet(900);
        // 汇总解析耗时与完成状态。
        metrics.parseFinish(true);
        // 开始统计新播放目标的起播与缓冲。
        metrics.begin();
        // 区分首帧等待和播放中的缓冲。
        metrics.state(true, false, true);
        now.addAndGet(2500);
        // 区分首帧等待和播放中的缓冲。
        metrics.state(false, true, true);
        now.addAndGet(1000);
        // 区分首帧等待和播放中的缓冲。
        metrics.state(true, false, true);
        now.addAndGet(4000);
        // 区分首帧等待和播放中的缓冲。
        metrics.state(false, true, true);
        // 拖动时排除人为触发的缓冲。
        metrics.seek();
        // 区分首帧等待和播放中的缓冲。
        metrics.state(true, false, true);
        now.addAndGet(3000);
        // 区分首帧等待和播放中的缓冲。
        metrics.state(false, true, true);
        // 区分首帧等待和播放中的缓冲。
        metrics.state(true, false, false);
        // 输出并结束上一轮播放统计。
        metrics.finish();
        assertTrue(events.get(0).contains("stage=parse duration_ms=900 success=1"));
        assertTrue(events.get(1).contains("stage=media startup_ms=2500"));
        assertTrue(events.get(3).contains("stage=buffer count=1 duration_ms=4000 total_ms=4000"));
        assertTrue(events.get(4).contains("buffers=1 buffer_ms=4000"));
        assertEquals(5, events.size());
    }
}
