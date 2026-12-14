package com.fongmi.android.tv.utils;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class SnifferTest {
    // 字面量先命中时不编译无效正则。
    @Test public void literalsPrecedeRegexAndMatchersAreIndependent() {
        // 先匹配全部字面量，再匹配正则。
        assertTrue(Sniffer.matches("video.mp4", List.of("[", ".mp4")));
        List<String> rules = List.of("video[0-9]+");
        // 先匹配全部字面量，再匹配正则。
        assertTrue(Sniffer.matches("/video12", rules));
        // 先匹配全部字面量，再匹配正则。
        assertFalse(Sniffer.matches("/video", rules));
    }
}
