package com.fongmi.android.tv.api.source;

import com.github.catvod.utils.Asset;
import com.github.catvod.utils.Trans;
import com.fongmi.android.tv.bean.Live;
import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import java.util.Collections;
import java.util.Map;
import java.util.Set;

/** 随包实测结果，以完整来源配置的摘要为键。 */
public final class SourceBaseline {
    @SerializedName("entries")
    private Map<String, Entry> entries = Collections.emptyMap();
    @SerializedName("disabledVod") private Set<String> disabledVod = Collections.emptySet();
    @SerializedName("hiddenVod") private Set<String> hiddenVod = Collections.emptySet();
    @SerializedName("disabledLive") private Set<String> disabledLive = Collections.emptySet();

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
    public Entry find(String key) { return entries == null ? null : entries.get(key); }

    // 查询实测评分，未知配置返回负数。
    public int score(String key) {
        // 查询实测结果，未知配置返回空。
        Entry entry = find(key);
        return entry == null ? -1 : entry.score;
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
        return disabledLive.stream().anyMatch(value -> Trans.t2s(false, value).equals(simplified));
    }

    // 兼容繁简转换后的直播评分标识。
    public String liveKey(Live live) {
        // 根据直播配置定位检测记录。
        String key = SourceProbeStore.key(live);
        // 查询实测结果，未知配置返回空。
        if (find(key) != null) return key;
        // 根据指定名称和直播配置定位检测记录。
        return SourceProbeStore.key(live, Trans.t2s(false, live.getName()));
    }

    public static final class Entry {
        @SerializedName("score") public int score = -1;
        @SerializedName("status") public int status;
    }
}
