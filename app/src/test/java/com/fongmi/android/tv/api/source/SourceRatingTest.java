package com.fongmi.android.tv.api.source;

import android.content.SharedPreferences;
import android.text.TextUtils;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.utils.ResUtil;
import com.github.catvod.utils.Prefers;
import com.github.catvod.utils.Trans;
import com.google.gson.Gson;
import org.junit.Test;
import org.mockito.MockedStatic;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class SourceRatingTest {
    // 验证直播抽样保留每条线路自己的请求头。
    @Test public void liveProbePreservesPerRouteHeaders() {
        String playlist = "#EXTM3U\n#EXTINF:-1 group-title=\"News\",One\n"
                + "#EXTVLCOPT:http-user-agent=FirstAgent\n#EXTVLCOPT:http-referrer=https://first.example/\n"
                + "https://example.org/one.m3u8\n#EXTINF:-1 group-title=\"News\",Two\n"
                + "#EXTVLCOPT:http-user-agent=SecondAgent\nhttps://example.org/two.m3u8\n"
                + "#EXTINF:-1 group-title=\"News\",Three\nhttps://example.org/three.m3u8\n";
        try (MockedStatic<TextUtils> text = mockStatic(TextUtils.class); MockedStatic<Trans> trans = mockStatic(Trans.class)) {
            text.when(() -> TextUtils.isEmpty(any())).thenAnswer(call -> {
                CharSequence value = call.getArgument(0);
                return value == null || value.length() == 0;
            });
            trans.when(Trans::pass).thenReturn(true);
            // 使用直播解析器抽取线路和请求头。
            List<SourceProbeService.LiveSample> samples = SourceProbeService.liveSamples("test", "https://example.org/list", playlist, Map.of("X-Base", "base"));
            assertEquals(2, samples.size());
            assertEquals("https://example.org/one.m3u8", samples.get(0).url);
            assertEquals("FirstAgent", samples.get(0).headers.get("User-Agent"));
            assertEquals("https://first.example/", samples.get(0).headers.get("Referer"));
            assertEquals("base", samples.get(0).headers.get("X-Base"));
            assertEquals("SecondAgent", samples.get(1).headers.get("User-Agent"));
        }
    }
    // 反查插件设置仅在检测进程内变化。
    @Test public void probePreferencesDoNotWriteUserSettings() {
        SharedPreferences original = mock(SharedPreferences.class);
        doReturn(Map.of("cache_key", "old", "volume", 7)).when(original).getAll();
        // 复制原有设置供隔离检测读取。
        ProbePreferences isolated = new ProbePreferences(original);
        assertEquals("old", isolated.getString("cache_key", ""));
        isolated.edit().putString("cache_key", "new").remove("volume").apply();
        assertEquals("new", isolated.getString("cache_key", ""));
        assertFalse(isolated.contains("volume"));
        verify(original, never()).edit();
        assertEquals("old", original.getAll().get("cache_key"));
    }
    // 反查隔离进程传参保留来源请求头。
    @Test public void probeSiteTransferPreservesRequestHeaders() {
        Gson gson = new Gson();
        Site site = gson.fromJson("{\"key\":\"test\",\"header\":{\"User-Agent\":\"agent\",\"Referer\":\"https://example.org\"}}", Site.class);
        Site restored = gson.fromJson(gson.toJson(site), Site.class);
        assertEquals(site.getHeader(), restored.getHeader());
        assertEquals("agent", restored.getHeader().get("User-Agent"));
    }
    // 反查检测结果并验证评分与等待状态隔离。
    @Test public void probeResultsSurviveReadBackAndAffectRanking() {
        Map<String, Integer> numbers = new HashMap<>();
        Map<String, String> strings = new HashMap<>();
        SharedPreferences prefs = mock(SharedPreferences.class);
        SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);
        when(prefs.getInt(anyString(), anyInt())).thenAnswer(call -> numbers.getOrDefault(call.getArgument(0), call.getArgument(1)));
        when(prefs.getString(anyString(), anyString())).thenAnswer(call -> strings.getOrDefault(call.getArgument(0), call.getArgument(1)));
        when(prefs.edit()).thenReturn(editor);
        when(editor.putInt(anyString(), anyInt())).thenAnswer(call -> { numbers.put(call.getArgument(0), call.getArgument(1)); return editor; });
        when(editor.putString(anyString(), anyString())).thenAnswer(call -> { strings.put(call.getArgument(0), call.getArgument(1)); return editor; });
        Site site = mock(Site.class), other = mock(Site.class);
        when(site.getKey()).thenReturn("tested");
        when(other.getKey()).thenReturn("other");
        try (MockedStatic<Prefers> preferences = mockStatic(Prefers.class); MockedStatic<ResUtil> resources = mockStatic(ResUtil.class)) {
            preferences.when(Prefers::getPrefers).thenReturn(prefs);
            resources.when(() -> ResUtil.getString(R.string.source_probe_unsupported)).thenReturn("不支持检测");
            resources.when(() -> ResUtil.getString(R.string.source_probe_failed)).thenReturn("检测失败");
            resources.when(() -> ResUtil.getString(R.string.source_probe_reason_response)).thenReturn("响应无效");
            // 根据点播配置定位检测记录。
            String key = SourceProbeStore.key(site);
            // 保存单个来源或线路的检测结果。
            SourceProbeStore.save(key, 80, SourceProbeStore.AVAILABLE, "");
            // 读取检测分数，未检测返回负数。
            assertEquals(80, SourceProbeStore.score(key));
            // 读取检测状态。
            assertEquals(SourceProbeStore.AVAILABLE, SourceProbeStore.status(key));
            // 记录搜索或播放样本并限制历史权重。
            SourceRating.record(site, false, true);
            // 读取来源的本机评分，未评分返回负数。
            assertEquals(77, SourceRating.score(site));
            clearInvocations(site);
            // 在来源名称后显示本机样本评分。
            assertTrue(SourceRating.label(site).endsWith(" [77]"));
            verify(site, times(1)).getHeader();
            // 按评分降序排列并保留同分来源原顺序。
            assertEquals(List.of(site, other), SourceRating.order(List.of(other, site)));
            // 防止同一来源重复安排检测。
            assertTrue(SourceProbeStore.enqueue(key));
            // 查询来源是否等待或正在检测。
            assertTrue(SourceProbeStore.pending(key));
            // 读取来源的本机评分，未评分返回负数。
            assertEquals(-1, SourceRating.score(site));
            // 清除来源的检测中标记。
            SourceProbeStore.complete(key);
            // 读取来源的本机评分，未评分返回负数。
            assertEquals(77, SourceRating.score(site));
            // 根据播放地址定位线路检测记录。
            String line = SourceProbeStore.lineKey("https://example.org/live$old");
            // 保存单个来源或线路的检测结果。
            SourceProbeStore.save(line, 0, SourceProbeStore.FAILED, "Timeout");
            // 读取检测状态。
            assertEquals(SourceProbeStore.FAILED, SourceProbeStore.status(SourceProbeStore.lineKey("https://example.org/live$new")));
            // 读取脱敏后的失败原因。
            assertEquals("Timeout", SourceProbeStore.reason(line));
            Live live = mock(Live.class);
            when(live.getName()).thenReturn("直播");
            // 根据直播配置定位检测记录。
            String liveKey = SourceProbeStore.key(live);
            // 保存单个来源或线路的检测结果。
            SourceProbeStore.save(liveKey, -1, SourceProbeStore.UNSUPPORTED, "UnsupportedSource");
            // 读取检测状态。
            assertEquals(SourceProbeStore.UNSUPPORTED, SourceProbeStore.status(liveKey));
            // 读取直播订阅评分，未评分返回负数。
            assertEquals(-1, SourceRating.score(live));
            // 为直播名称追加本机评分。
            assertEquals("直播 [不支持检测]", SourceRating.label(live));
            when(site.getName()).thenReturn("点播");
            // 保存单个来源或线路的检测结果。
            SourceProbeStore.save(key, 0, SourceProbeStore.FAILED, "IllegalArgumentException");
            // 在来源名称后显示本机样本评分。
            assertEquals("点播 [17 检测失败: 响应无效]", SourceRating.label(site));
        }
    }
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
