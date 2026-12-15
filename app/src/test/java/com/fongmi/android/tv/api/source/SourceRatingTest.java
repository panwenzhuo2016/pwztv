package com.fongmi.android.tv.api.source;

import android.text.TextUtils;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Live;
import com.github.catvod.utils.Prefers;
import com.google.gson.Gson;
import org.junit.Test;
import org.mockito.MockedStatic;
import java.util.List;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class SourceRatingTest {
    // 验证来源序列化保留请求头。
    @Test public void siteTransferPreservesRequestHeaders() {
        Gson gson = new Gson();
        Site site = gson.fromJson("{\"key\":\"test\",\"header\":{\"User-Agent\":\"agent\",\"Referer\":\"https://example.org\"}}", Site.class);
        Site restored = gson.fromJson(gson.toJson(site), Site.class);
        assertEquals(site.getHeader(), restored.getHeader());
        assertEquals("agent", restored.getHeader().get("User-Agent"));
    }
    // 静态评分与设备历史隔离并保持排序稳定。
    @Test public void baselineScoresStayFixedAndSortUnknownLast() {
        Site high = mock(Site.class), tie = mock(Site.class), low = mock(Site.class), unknown = mock(Site.class);
        when(high.getKey()).thenReturn("high");
        when(tie.getKey()).thenReturn("tie");
        when(low.getKey()).thenReturn("low");
        when(unknown.getKey()).thenReturn("unknown");
        when(high.getName()).thenReturn("High");
        String highKey = SourceProbeStore.key(high), tieKey = SourceProbeStore.key(tie), lowKey = SourceProbeStore.key(low);
        String json = "{\"entries\":{\"" + highKey + "\":{\"score\":80,\"status\":1},\"" + tieKey
                + "\":{\"score\":80,\"status\":1},\"" + lowKey + "\":{\"score\":20,\"status\":1}}}";
        SourceBaseline baseline = new Gson().fromJson(json, SourceBaseline.class);
        try (MockedStatic<SourceBaseline> data = mockStatic(SourceBaseline.class); MockedStatic<Prefers> prefs = mockStatic(Prefers.class)) {
            data.when(SourceBaseline::get).thenReturn(baseline);
            // 按评分降序排列并保留同分来源原顺序。
            assertEquals(List.of(tie, high, low, unknown), SourceRating.order(List.of(unknown, tie, low, high)));
            // 为点播名称追加随包评分。
            assertEquals("High [80]", SourceRating.label(high));
            // 读取随包点播评分，未评分返回负数。
            assertEquals(-1, SourceRating.score(unknown));
            when(high.getApi()).thenReturn("https://different.example");
            // 读取随包点播评分，未评分返回负数。
            assertEquals(-1, SourceRating.score(high));
            prefs.verifyNoInteractions();
        }
    }

    // 实测归档按完整标识区分停用和未评分来源。
    @Test public void baselineKeepsDisabledAndUnknownDistinct() {
        SourceBaseline baseline = new Gson().fromJson("{\"disabledVod\":[\"old\"],\"entries\":{\"old\":{\"score\":0,\"status\":4},\"live\":{\"score\":60,\"status\":2}}}", SourceBaseline.class);
        // 阻止停用的内置点播源经订阅更新恢复。
        assertTrue(baseline.disabledVod("old"));
        // 阻止停用的内置点播源经订阅更新恢复。
        assertFalse(baseline.disabledVod("new"));
        // 查询实测评分，未知配置返回负数。
        assertEquals(-1, baseline.score("new"));
        // 查询实测评分，未知配置返回负数。
        assertEquals(60, baseline.score("live"));
    }
    // 订阅更新后同一停用源仍被过滤，新源保留。
    @Test public void builtinFilterKeepsDisabledSourcesOutAfterUpdate() {
        SourceBaseline baseline = new Gson().fromJson("{\"disabledVod\":[\"old\"],\"disabledLive\":[\"Old live\"]}", SourceBaseline.class);
        com.google.gson.JsonElement old = com.google.gson.JsonParser.parseString("{\"key\":\"old\",\"api\":\"https://updated.example\"}");
        com.google.gson.JsonElement fresh = com.google.gson.JsonParser.parseString("{\"key\":\"fresh\"}");
        com.google.gson.JsonElement oldLive = com.google.gson.JsonParser.parseString("{\"name\":\"Old live\"}");
        com.google.gson.JsonElement freshLive = com.google.gson.JsonParser.parseString("{\"name\":\"New live\"}");
        try (MockedStatic<SourceBaseline> data = mockStatic(SourceBaseline.class)) {
            data.when(SourceBaseline::get).thenReturn(baseline);
            // 过滤重复实测失败的内置点播源。
            assertFalse(SourceCatalog.enabledSite(old));
            // 过滤重复实测失败的内置点播源。
            assertTrue(SourceCatalog.enabledSite(fresh));
            // 过滤重复实测失败的内置直播源。
            assertFalse(SourceCatalog.enabledLive(oldLive));
            // 过滤重复实测失败的内置直播源。
            assertTrue(SourceCatalog.enabledLive(freshLive));
        }
    }

    // 隐藏推送入口并保留实际来源配置。
    @Test public void builtinCatalogKeepsHiddenPushUsableAcrossUpdates() {
        SourceBaseline baseline = new Gson().fromJson("{\"hiddenVod\":[\"push_agent\",\"helper\"],\"disabledVod\":[\"blocked\"]}", SourceBaseline.class);
        SourceManifest manifest = new SourceManifest();
        manifest.vod = new SourceManifest.Entry();
        String direct = "[{\"key\":\"push_agent\",\"api\":\"csp_PushGuard\",\"ext\":\"keep\"},{\"key\":\"normal\"}]";
        String subscription = "{\"sites\":[{\"key\":\"push_agent\",\"api\":\"duplicate\"},{\"key\":\"helper\",\"api\":\"helper_api\"},{\"key\":\"blocked\"}]}";
        try (MockedStatic<SourceBaseline> baselineMock = mockStatic(SourceBaseline.class);
             MockedStatic<SourceManifest> manifestMock = mockStatic(SourceManifest.class);
             MockedStatic<SourceSubscriptions> subscriptions = mockStatic(SourceSubscriptions.class);
             MockedStatic<com.github.catvod.utils.Asset> assets = mockStatic(com.github.catvod.utils.Asset.class)) {
            baselineMock.when(SourceBaseline::get).thenReturn(baseline);
            manifestMock.when(SourceManifest::get).thenReturn(manifest);
            subscriptions.when(() -> SourceSubscriptions.cached(manifest.vod, SourceValidator.Kind.VOD)).thenReturn(subscription);
            assets.when(() -> com.github.catvod.utils.Asset.read("sources/direct.json")).thenReturn(direct);
            // 使用有效点播快照并后台更新订阅。
            com.google.gson.JsonArray sites = com.google.gson.JsonParser.parseString(SourceCatalog.vod()).getAsJsonObject().getAsJsonArray("sites");
            assertEquals(3, sites.size());
            com.google.gson.JsonObject push = sites.get(0).getAsJsonObject();
            assertEquals("push_agent", push.get("key").getAsString());
            assertEquals("csp_PushGuard", push.get("api").getAsString());
            assertEquals("keep", push.get("ext").getAsString());
            assertEquals(1, push.get("hide").getAsInt());
            assertFalse(sites.get(1).getAsJsonObject().has("hide"));
            assertEquals("helper", sites.get(2).getAsJsonObject().get("key").getAsString());
            assertEquals(1, sites.get(2).getAsJsonObject().get("hide").getAsInt());
        }
    }

    // 直播聚合也跳过停用的内置订阅。
    @Test public void aggregateSkipsDisabledBuiltinSubscription() {
        SourceBaseline baseline = new Gson().fromJson("{\"disabledLive\":[\"Old live\"]}", SourceBaseline.class);
        SourceManifest.Entry entry = new SourceManifest.Entry();
        entry.id = "old";
        entry.name = "Old live";
        try (MockedStatic<SourceBaseline> data = mockStatic(SourceBaseline.class); MockedStatic<TextUtils> text = mockStatic(TextUtils.class)) {
            data.when(SourceBaseline::get).thenReturn(baseline);
            text.when(() -> TextUtils.isEmpty(any())).thenAnswer(call -> {
                CharSequence value = call.getArgument(0);
                return value == null || value.length() == 0;
            });
            // 查询内置订阅是否通过重复实测。
            assertFalse(LiveCatalog.enabled(entry));
            entry.name = "New live";
            // 查询内置订阅是否通过重复实测。
            assertTrue(LiveCatalog.enabled(entry));
        }
    }
    // 繁体展示名称仍能匹配实测评分和停用规则。
    @Test public void traditionalLiveNamesUseTheSameBaseline() {
        Live live = mock(Live.class);
        when(live.getName()).thenReturn("國內頻道");
        when(live.getUrl()).thenReturn("builtin://source/cn");
        // 根据指定名称和直播配置定位检测记录。
        String key = SourceProbeStore.key(live, "国内频道");
        SourceBaseline baseline = new Gson().fromJson("{\"disabledLive\":[\"国内频道\"],\"entries\":{\"" + key + "\":{\"score\":80}}}", SourceBaseline.class);
        // 阻止停用的内置直播源经订阅更新恢复。
        assertTrue(baseline.disabledLive("國內頻道"));
        // 兼容繁简转换后的直播评分标识。
        assertEquals(key, baseline.liveKey(live));
    }
}
