package com.fongmi.android.tv.api.source;

import android.content.SharedPreferences;
import com.fongmi.android.tv.bean.Site;
import com.github.catvod.utils.Prefers;
import org.junit.Test;
import org.mockito.MockedStatic;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class SourceRatingTest {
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
}
