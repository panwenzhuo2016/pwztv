package com.fongmi.android.tv.model;

import org.junit.Test;
import static org.junit.Assert.*;

public class HomeUpdateGateTest {
    // 浏览期间保留最新结果，离开时只交付一次。
    @Test public void browsingDefersOnlyTheLatestSameSourceResult() {
        HomeUpdateGate<String> gate = new HomeUpdateGate<>();
        // 浏览当前来源时暂存最新首页结果。
        assertTrue(gate.defer("old", true, true));
        // 浏览当前来源时暂存最新首页结果。
        assertTrue(gate.defer("new", true, true));
        // 取出并清除待展示的首页结果。
        assertEquals("new", gate.take());
        // 取出并清除待展示的首页结果。
        assertNull(gate.take());
    }

    // 换源和非浏览状态立即显示新结果。
    @Test public void switchingSourceOrLeavingContentDoesNotKeepStaleResult() {
        HomeUpdateGate<String> gate = new HomeUpdateGate<>();
        // 浏览当前来源时暂存最新首页结果。
        assertTrue(gate.defer("old", true, true));
        // 浏览当前来源时暂存最新首页结果。
        assertFalse(gate.defer("new source", false, true));
        // 取出并清除待展示的首页结果。
        assertNull(gate.take());
        // 浏览当前来源时暂存最新首页结果。
        assertFalse(gate.defer("refresh", true, false));
        // 浏览当前来源时暂存最新首页结果。
        assertTrue(gate.defer("pending", true, true));
        // 换源或销毁时丢弃旧结果。
        gate.clear();
        // 取出并清除待展示的首页结果。
        assertNull(gate.take());
    }
}
