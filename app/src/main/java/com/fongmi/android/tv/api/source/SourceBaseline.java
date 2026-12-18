package com.fongmi.android.tv.api.source;

import com.github.catvod.utils.Asset;
import com.github.catvod.utils.Trans;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Site;
import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 随包实测结果，以完整来源配置的摘要为键。 */
public final class SourceBaseline {
    @SerializedName("entries")
    private Map<String, Entry> entries = Collections.emptyMap();
    @SerializedName("aliases")
    private Map<String, String> aliases = Collections.emptyMap();
    @SerializedName("vodTypes")
    private Map<String, Integer> vodTypes = Collections.emptyMap();
    @SerializedName("disabledVod") private Set<String> disabledVod = Collections.emptySet();
    @SerializedName("hiddenVod") private Set<String> hiddenVod = Collections.emptySet();
    @SerializedName("disabledLive") private Set<String> disabledLive = Collections.emptySet();
    private transient volatile Set<String> simplifiedDisabledLive;

    private static final class Holder {
        // 加载失败时保留来源并显示未评分。
        static final SourceBaseline VALUE = read();
    }

    // 加载失败时保留来源并显示未评分。
    private static SourceBaseline read() {
        SourceBaseline baseline = new Gson().fromJson(Asset.read("sources/ratings.json"), SourceBaseline.class);
        return baseline == null ? new SourceBaseline() : baseline;
    }

    // 读取随包实测结果。
    public static SourceBaseline get() { return Holder.VALUE; }

    // 查询实测结果，未知配置返回空。
    public Entry find(String key) {
        if (entries == null) return null;
        Entry entry = entries.get(key);
        return entry != null || aliases == null ? entry : entries.get(aliases.get(key));
    }

    // 查询实测评分，未知配置返回负数。
    public int score(String key) {
        // 查询实测结果，未知配置返回空。
        Entry entry = find(key);
        return entry == null ? -1 : entry.score;
    }

    // 查找原始点播配置及插件版本兼容评分。
    public String vodKey(Site site) {
        // 返回当前来源最初配置的扩展内容。
        // 根据指定扩展内容定位点播检测记录。
        String key = SourceProbeStore.key(site, site.getConfiguredExt());
        // 查询实测结果，未知配置返回空。
        if (find(key) != null && matchesVodType(key, site.getType())) return key;
        // 忽略插件校验版本并保留来源配置差异。
        key = SourceProbeStore.stableKey(site);
        // 校验解析类型避免不同来源共用评分。
        return matchesVodType(key, site.getType()) ? key : "";
    }

    // 校验解析类型避免不同来源共用评分。
    private boolean matchesVodType(String key, Integer type) {
        if (vodTypes == null) return true;
        String original = aliases == null ? key : aliases.getOrDefault(key, key);
        Integer expected = vodTypes.get(original);
        return expected == null || expected.equals(type);
    }

    // 阻止停用的内置点播源经订阅更新恢复。
    public boolean disabledVod(String key) { return disabledVod != null && disabledVod.contains(key); }

    // 保留功能所需的内置隐藏来源。
    public boolean hiddenVod(String key) { return hiddenVod != null && hiddenVod.contains(key); }

    // 阻止停用的内置直播源经订阅更新恢复。
    public boolean disabledLive(String name) {
        if (disabledLive == null) return false;
        if (disabledLive.contains(name)) return true;
        String simplified = Trans.t2s(false, name);
        if (disabledLive.contains(null)) return disabledLive.stream().anyMatch(value -> Trans.t2s(false, value).equals(simplified));
        Set<String> cached = simplifiedDisabledLive;
        if (cached == null) {
            Set<String> values = new HashSet<>();
            for (String value : disabledLive) values.add(Trans.t2s(false, value));
            simplifiedDisabledLive = cached = Collections.unmodifiableSet(values);
        }
        return cached.contains(simplified);
    }

    // 兼容繁简转换后的直播评分标识。
    public String liveKey(Live live) {
        // 根据直播配置定位检测记录。
        String key = SourceProbeStore.key(live);
        // 查询实测结果，未知配置返回空。
        if (find(key) != null) return key;
        // 根据指定名称和直播配置定位检测记录。
        String simplified = Trans.t2s(false, live.getName());
        // 根据指定名称和直播配置定位检测记录。
        key = SourceProbeStore.key(live, simplified);
        // 查询实测结果，未知配置返回空。
        if (find(key) != null) return key;
        // 忽略插件校验版本并保留直播配置差异。
        key = SourceProbeStore.stableKey(live, live.getName());
        // 查询实测结果，未知配置返回空。
        if (find(key) != null) return key;
        // 忽略插件校验版本并保留直播配置差异。
        return SourceProbeStore.stableKey(live, simplified);
    }

    public static final class Entry {
        @SerializedName("score") public int score = -1;
        @SerializedName("status") public int status;
    }
}
