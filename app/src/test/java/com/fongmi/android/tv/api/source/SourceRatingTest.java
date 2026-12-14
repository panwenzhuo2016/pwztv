package com.fongmi.android.tv.api.source;

import android.content.SharedPreferences;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Live;
import com.github.catvod.utils.Prefers;
import org.junit.Test;
import org.mockito.MockedStatic;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class SourceRatingTest {
    // 反查直播评分并验证高分与屏蔽线路的选择。
    @Test public void liveScoresArePersistedAndPreferred() {
        Map<String, Integer> saved = new HashMap<>();
        SharedPreferences prefs = mock(SharedPreferences.class);
        SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);
        when(prefs.getInt(anyString(), anyInt())).thenAnswer(call -> saved.getOrDefault(call.getArgument(0), call.getArgument(1)));
        when(prefs.edit()).thenReturn(editor);
        when(editor.putInt(anyString(), anyInt())).thenAnswer(call -> {
            saved.put(call.getArgument(0), call.getArgument(1));
            return editor;
        });
        Live live = mock(Live.class);
        when(live.getName()).thenReturn("Live");
        when(live.getUrl()).thenReturn("https://example.org/list");
        when(live.getApi()).thenReturn("");
        try (MockedStatic<Prefers> preferences = mockStatic(Prefers.class)) {
            preferences.when(Prefers::getPrefers).thenReturn(prefs);
            // 记录直播订阅加载结果。
            SourceRating.record(live, true);
            // 为直播名称追加本机评分。
            assertEquals("Live [67]", SourceRating.label(live));
            // 记录直播线路播放结果。
            SourceRating.recordLine("https://example.org/low$old", false);
            // 记录直播线路播放结果。
            SourceRating.recordLine("https://example.org/high$old", true);
            // 为线路名称追加本机评分。
            assertEquals("High [67]", SourceRating.lineLabel("High", "https://example.org/high$new"));
            List<String> routes = List.of("https://example.org/unknown", "https://example.org/low", "https://example.org/high");
            LiveLineStore store = new LiveLineStore("", value -> {});
            // 选择可用的最高评分线路并保持同分顺序。
            assertEquals(2, store.best(routes, -1, url -> true));
            // 保存或解除内容不符标记并立即持久化。
            store.setBlocked(routes.get(2), true);
            // 选择可用的最高评分线路并保持同分顺序。
            assertEquals(1, store.best(routes, -1, url -> true));
            // 读取直播线路评分，忽略展示名称。
            assertEquals(-1, SourceRating.lineScore(routes.get(0)));
        }
    }
    // 验证评分权重和平滑不会把无样本当作满分。
    @Test public void scoreUsesOnlyObservedSearchAndPlayback() {
        // 按搜索和播放样本计算平滑后的可信度。
        assertEquals(-1, SourceRating.estimate(0, 0, 0, 0));
        // 按搜索和播放样本计算平滑后的可信度。
        assertEquals(67, SourceRating.estimate(1, 0, 0, 0));
        // 按搜索和播放样本计算平滑后的可信度。
        assertEquals(83, SourceRating.estimate(1, 0, 1, 0));
        // 按搜索和播放样本计算平滑后的可信度。
        assertEquals(56, SourceRating.estimate(1, 0, 1, 1));
    }

    // 写入后反查评分并验证不同来源配置相互隔离。
    @Test public void recordsAndReadsBackBySourceIdentity() {
        Map<String, Integer> saved = new HashMap<>();
        SharedPreferences prefs = mock(SharedPreferences.class);
        SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);
        when(prefs.getInt(anyString(), anyInt())).thenAnswer(call -> saved.getOrDefault(call.getArgument(0), call.getArgument(1)));
        when(prefs.edit()).thenReturn(editor);
        when(editor.putInt(anyString(), anyInt())).thenAnswer(call -> {
            saved.put(call.getArgument(0), call.getArgument(1));
            return editor;
        });
        Site site = mock(Site.class);
        when(site.getKey()).thenReturn("source");
        when(site.getName()).thenReturn("Example");
        when(site.getApi()).thenReturn("https://example.org/api");
        when(site.getJar()).thenReturn("");
        try (MockedStatic<Prefers> preferences = mockStatic(Prefers.class)) {
            preferences.when(Prefers::getPrefers).thenReturn(prefs);
            // 在来源名称后显示本机样本评分。
            assertEquals("Example [--]", SourceRating.label(site));
            // 记录搜索或播放样本并限制历史权重。
            SourceRating.record(site, false, true);
            // 在来源名称后显示本机样本评分。
            assertEquals("Example [67]", SourceRating.label(site));
            // 记录搜索或播放样本并限制历史权重。
            SourceRating.record(site, true, true);
            // 在来源名称后显示本机样本评分。
            assertEquals("Example [83]", SourceRating.label(site));
            // 记录搜索或播放样本并限制历史权重。
            SourceRating.record(site, true, false);
            // 在来源名称后显示本机样本评分。
            assertEquals("Example [56]", SourceRating.label(site));
            when(site.getApi()).thenReturn("https://other.example/api");
            // 在来源名称后显示本机样本评分。
            assertEquals("Example [--]", SourceRating.label(site));
            when(site.getApi()).thenReturn("https://example.org/api");
            // 在来源名称后显示本机样本评分。
            assertEquals("Example [56]", SourceRating.label(site));
        }
    }

    // 高分优先且未评分排最后，同分维持输入顺序。
    @Test public void orderPlacesUnknownAfterScoredAndKeepsTiesStable() {
        Map<String, Integer> saved = new HashMap<>();
        SharedPreferences prefs = mock(SharedPreferences.class);
        SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);
        when(prefs.getInt(anyString(), anyInt())).thenAnswer(call -> saved.getOrDefault(call.getArgument(0), call.getArgument(1)));
        when(prefs.edit()).thenReturn(editor);
        when(editor.putInt(anyString(), anyInt())).thenAnswer(call -> {
            saved.put(call.getArgument(0), call.getArgument(1));
            return editor;
        });
        Site high = mock(Site.class), tie = mock(Site.class), low = mock(Site.class), unknown = mock(Site.class);
        when(high.getKey()).thenReturn("high");
        when(tie.getKey()).thenReturn("tie");
        when(low.getKey()).thenReturn("low");
        when(unknown.getKey()).thenReturn("unknown");
        try (MockedStatic<Prefers> preferences = mockStatic(Prefers.class)) {
            preferences.when(Prefers::getPrefers).thenReturn(prefs);
            // 记录搜索或播放样本并限制历史权重。
            SourceRating.record(high, true, true);
            // 记录搜索或播放样本并限制历史权重。
            SourceRating.record(tie, true, true);
            // 记录搜索或播放样本并限制历史权重。
            SourceRating.record(low, false, false);
            List<Site> input = List.of(unknown, tie, low, high);
            // 按评分降序排列并保留同分来源原顺序。
            assertEquals(List.of(tie, high, low, unknown), SourceRating.order(input));
            assertEquals(List.of(unknown, tie, low, high), input);
        }
    }
}
