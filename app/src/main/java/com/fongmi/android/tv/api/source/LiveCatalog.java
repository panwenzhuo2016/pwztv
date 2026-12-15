package com.fongmi.android.tv.api.source;

import com.fongmi.android.tv.api.LiveParser;
import com.fongmi.android.tv.bean.Live;
import com.github.catvod.crawler.SpiderDebug;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class LiveCatalog {
    // 识别内置或用户定义的直播聚合入口。
    public static boolean accepts(Live live) {
        // 获取用户配置的直播聚合订阅。
        return live.getUrl().startsWith("builtin://") || !live.getSources().isEmpty();
    }

    // 查询内置订阅是否通过重复实测。
    static boolean enabled(SourceManifest.Entry entry) {
        // 读取随包实测结果。
        // 阻止停用的内置直播源经订阅更新恢复。
        return !SourceBaseline.get().disabledLive(entry.name);
    }

    // 并行更新清单并用有效快照聚合频道。
    public static void load(Live target) {
        // 获取内置订阅与失败切换策略。
        SourceManifest policy = SourceManifest.get();
        List<SourceManifest.Entry> entries = new ArrayList<>();
        Map<SourceManifest.Entry, Integer> scores = new IdentityHashMap<>();
        // 获取用户配置的直播聚合订阅。
        List<Live> custom = target.getSources();
        if (custom.isEmpty()) {
            for (SourceManifest.Entry entry : policy.live) {
                // 查询内置订阅是否通过重复实测。
                if (enabled(entry) && (!target.getUrl().startsWith("builtin://source/") || target.getUrl().equals("builtin://source/" + entry.id))) entries.add(entry);
            }
        } else {
            // 按评分降序排列直播订阅且保留同分顺序。
            List<Live> ranked = SourceRating.orderLives(custom);
            for (Live source : ranked.subList(0, Math.min(ranked.size(), policy.maxSubscriptions))) {
                SourceManifest.Entry entry = new SourceManifest.Entry();
                entry.id = entry.name = source.getName();
                entry.url = source.getUrl();
                entry.headers = source.getHeaders();
                entries.add(entry);
                // 读取随包直播订阅评分，未评分返回负数。
                scores.put(entry, SourceRating.score(source));
            }
        }
        if (custom.isEmpty()) for (SourceManifest.Entry entry : entries) {
            Live source = new Live(entry.name, "builtin://source/" + entry.id);
            source.setJar(target.getJar());
            // 读取随包直播订阅评分，未评分返回负数。
            scores.put(entry, SourceRating.score(source));
        }
        // 先聚合高评分订阅，保证线路数量限制优先保留高分源。
        entries.sort((left, right) -> Integer.compare(scores.get(right), scores.get(left)));
        List<Future<String>> updates = new ArrayList<>();
        for (SourceManifest.Entry entry : entries) {
            // 去重安排订阅更新且不阻塞缓存读取。
            updates.add(SourceSubscriptions.refresh(entry, SourceValidator.Kind.LIVE));
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(policy.initialWaitSeconds);
        LiveMerger merger = new LiveMerger(target, policy.maxChannelRoutes);
        for (int i = 0; i < entries.size(); i++) {
            if (Thread.currentThread().isInterrupted()) return;
            SourceManifest.Entry entry = entries.get(i);
            // 获取有效缓存或随包提供的订阅快照。
            String text = SourceSubscriptions.cached(entry, SourceValidator.Kind.LIVE);
            Future<String> update = updates.get(i);
            if (text.isEmpty() && update != null && System.nanoTime() < deadline) {
                try {
                    text = update.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception error) {
                    SpiderDebug.log("sources", "source=%s initial load failed: %s", entry.id, error.getClass().getSimpleName());
                }
            }
            if (text.isEmpty()) continue;
            Live source = new Live(entry.name, entry.url);
            LiveParser.text(source, text);
            // 合并同台线路并保留各源请求参数。
            merger.add(source, entry);
        }
        // 固定分类顺序并优先展示国内频道。
        merger.finish();
        SpiderDebug.log("sources", "source=%s groups=%d", target.getName(), target.getGroups().size());
    }
}
