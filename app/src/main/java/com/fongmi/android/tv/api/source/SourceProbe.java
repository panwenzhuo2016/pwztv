package com.fongmi.android.tv.api.source;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.event.RefreshEvent;
import com.github.catvod.crawler.SpiderDebug;
import com.google.gson.JsonObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

public final class SourceProbe {
    private static final long TIMEOUT_MS = 30000;
    private static final long RESTART_DELAY_MS = 1500;
    private static final SourceProbe INSTANCE = new SourceProbe();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Messenger reply = new Messenger(new Handler(Looper.getMainLooper(), this::receive));
    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    private ServiceConnection connection;
    private Job current;
    private int sequence, pid;
    private boolean cooling;
    private volatile String vodNetwork = "{}", liveNetwork = "{}";

    private SourceProbe() {}

    // 重新检测当前配置中的点播与直播来源。
    public static void retestAll() {
        // 首次加载时安排全部点播来源检测。
        vod(VodConfig.get().getSites(), true);
        // 首次加载时安排全部直播订阅检测。
        live(LiveConfig.get().getLives(), true);
    }

    private static final class Job {
        final String key;
        final Site site;
        final Live live;
        final int id;
        final List<String> members;
        final String network;

        // 保存单次检测的来源与轮次。
        Job(String key, Site site, Live live, int id, List<String> members, String network) {
            this.key = key;
            this.site = site;
            this.live = live;
            this.id = id;
            this.members = members;
            this.network = network;
        }
    }

    // 保存点播配置中的网络解析规则。
    public static void configureVod(JsonObject config) {
        // 提取代理、域名及请求头规则。
        INSTANCE.vodNetwork = network(config);
    }

    // 保存直播配置中的网络解析规则。
    public static void configureLive(JsonObject config) {
        // 提取代理、域名及请求头规则。
        INSTANCE.liveNetwork = network(config);
    }

    // 提取代理、域名及请求头规则。
    private static String network(JsonObject config) {
        JsonObject result = new JsonObject();
        for (String key : List.of("headers", "proxy", "hosts")) if (config.has(key)) result.add(key, config.get(key).deepCopy());
        return result.toString();
    }

    // 首次加载时安排全部点播来源检测。
    public static void vod(List<Site> sites, boolean force) {
        // 交替安排直接接口和插件来源。
        List<Site> snapshot = interleave(sites);
        App.post(() -> {
            for (int index = snapshot.size() - 1; index >= 0; index--) {
                Site site = snapshot.get(index);
                if (site == null || site.getKey().isEmpty() || "all".equals(site.getKey())) continue;
                // 根据点播配置定位检测记录。
                INSTANCE.enqueue(SourceProbeStore.key(site), site, null, force);
            }
            // 安排下一个未完成的隔离检测。
            INSTANCE.next();
        });
    }

    // 交替安排直接接口和插件来源。
    private static List<Site> interleave(List<Site> sites) {
        List<Site> direct = new ArrayList<>(), plugins = new ArrayList<>(), result = new ArrayList<>();
        for (Site site : sites) {
            if (site == null) continue;
            (site.getType() == 3 ? plugins : direct).add(site);
        }
        for (int index = 0; index < Math.max(direct.size(), plugins.size()); index++) {
            if (index < direct.size()) result.add(direct.get(index));
            if (index < plugins.size()) result.add(plugins.get(index));
        }
        return result;
    }

    // 首次加载时安排全部直播订阅检测。
    public static void live(List<Live> lives, boolean force) {
        List<Live> snapshot = new ArrayList<>(lives);
        App.post(() -> {
            List<Live> aggregates = new ArrayList<>();
            List<String> builtinMembers = new ArrayList<>();
            for (Live live : snapshot) {
                if (live == null || live.getName().isEmpty()) continue;
                // 获取用户配置的直播聚合订阅。
                for (Live child : live.getSources()) {
                    if (child == null || child.getName().isEmpty()) continue;
                    // 根据直播配置定位检测记录。
                    String key = SourceProbeStore.key(child);
                    INSTANCE.enqueue(key, null, child, force);
                }
                if ("builtin://aggregate".equals(live.getUrl())) {
                    aggregates.add(live);
                    continue;
                }
                // 根据直播配置定位检测记录。
                String key = SourceProbeStore.key(live);
                if (live.getUrl().startsWith("builtin://source/")) builtinMembers.add(key);
                INSTANCE.enqueue(key, null, live, force);
            }
            for (Live aggregate : aggregates) {
                List<String> members = new ArrayList<>();
                if (aggregate.getSources().isEmpty()) members.addAll(builtinMembers);
                else for (Live child : aggregate.getSources()) {
                    if (child == null || child.getName().isEmpty()) continue;
                    // 根据直播配置定位检测记录。
                    members.add(SourceProbeStore.key(child));
                }
                // 根据直播配置定位检测记录。
                String key = SourceProbeStore.key(aggregate);
                if (!force && SourceProbeStore.score(key) >= 0 && members.stream().noneMatch(SourceProbeStore::pending)) continue;
                // 防止同一来源重复安排检测。
                if (SourceProbeStore.enqueue(key)) INSTANCE.queue.add(new Job(key, null, aggregate, ++INSTANCE.sequence, new ArrayList<>(members), INSTANCE.liveNetwork));
            }
            // 安排下一个未完成的隔离检测。
            INSTANCE.next();
        });
    }

    // 查询来源是否在等待或进行检测。
    public static boolean pending(String key) {
        // 查询来源是否等待或正在检测。
        return SourceProbeStore.pending(key);
    }

    // 避免重复排队并保留已完成的检测记录。
    private void enqueue(String key, Site site, Live live, boolean force) {
        // 读取检测状态及隔离进程异常原因。
        int status = SourceProbeStore.status(key);
        boolean interrupted = status == SourceProbeStore.FAILED && "ProcessError".equals(SourceProbeStore.reason(key));
        if (!force && !interrupted && (SourceProbeStore.score(key) >= 0 || status == SourceProbeStore.UNSUPPORTED)) return;
        // 防止同一来源重复安排检测。
        if (!SourceProbeStore.enqueue(key)) return;
        Job job = new Job(key, site, live, ++sequence, null, site == null ? liveNetwork : vodNetwork);
        if (site == null) queue.addLast(job);
        else queue.addFirst(job);
    }

    // 安排下一个未完成的隔离检测。
    private void next() {
        if (current != null || cooling || queue.isEmpty()) return;
        current = queue.remove();
        Job job = current;
        if (job.members != null) {
            int total = 0, count = 0;
            for (String member : job.members) {
                // 读取检测分数，未检测返回负数。
                int score = SourceProbeStore.score(member);
                if (score >= 0) { total += score; count++; }
            }
            // 保存当前检测结果并释放独立进程。
            finish(job, count == 0 ? 0 : total / count, count == 0 ? SourceProbeStore.EMPTY : SourceProbeStore.AVAILABLE, "", null);
            return;
        }
        connection = new ServiceConnection() {
            // 连接独立进程并发送当前来源。
            @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                if (current != job) return;
                try {
                    Message message = Message.obtain(null, 1, job.id, 0);
                    message.replyTo = reply;
                    Bundle input = new Bundle();
                    input.putString("network", job.network);
                    if (job.site != null) input.putString("site_json", App.gson().toJson(job.site));
                    else {
                        input.putString("name", job.live.getName());
                        input.putString("url", job.live.getUrl());
                        input.putString("api", job.live.getApi());
                        input.putString("ext", job.live.getExt());
                        input.putString("jar", job.live.getJar());
                        input.putString("headers", App.gson().toJson(job.live.getHeaders()));
                    }
                    message.setData(input);
                    new Messenger(binder).send(message);
                } catch (RemoteException error) {
                    // 停止无法执行的队列并保留未检测状态。
                    abort(job, "ConnectionError");
                }
            }

            // 将隔离进程意外退出记为检测失败。
            @Override public void onServiceDisconnected(ComponentName name) {
                if (current == job) {
                    boolean started = pid != 0;
                    pid = 0;
                    // 保存当前检测结果并释放独立进程。
                    if (started) finish(job, -1, SourceProbeStore.INCOMPLETE, "ProcessError", null);
                    // 停止无法执行的队列并保留未检测状态。
                    else abort(job, "ProcessError");
                }
            }
        };
        Intent intent = new Intent(App.get(), SourceProbeService.class);
        boolean bound;
        try {
            bound = App.get().bindService(intent, connection, Context.BIND_AUTO_CREATE);
        } catch (RuntimeException error) {
            SpiderDebug.log("source-probe", "bind failed: %s", error.getClass().getSimpleName());
            bound = false;
        }
        if (!bound) {
            connection = null;
            // 停止无法执行的队列并保留未检测状态。
            abort(job, "BindError");
            return;
        }
        handler.postDelayed(() -> {
            if (current == job) {
                // 保存当前检测结果并释放独立进程。
                if (pid != 0) finish(job, 0, SourceProbeStore.TIMEOUT, "Timeout", null);
                // 停止无法执行的队列并保留未检测状态。
                else abort(job, "BindTimeout");
            }
        }, TIMEOUT_MS);
    }

    // 停止无法执行的队列并保留未检测状态。
    private void abort(Job job, String reason) {
        while (!queue.isEmpty()) {
            Job waiting = queue.remove();
            // 保存单个来源或线路的检测结果。
            SourceProbeStore.save(waiting.key, -1, SourceProbeStore.INCOMPLETE, reason);
            // 清除来源的检测中标记。
            SourceProbeStore.complete(waiting.key);
        }
        // 保存当前检测结果并释放独立进程。
        finish(job, -1, SourceProbeStore.INCOMPLETE, reason, null);
    }

    // 接收隔离进程的标识和检测结果。
    private boolean receive(Message message) {
        Job job = current;
        if (job == null || job.id != message.arg1) return true;
        pid = message.arg2;
        if (message.what == 2) {
            Bundle output = message.getData();
            // 保存当前检测结果并释放独立进程。
            finish(job, output.getInt("score"), output.getInt("status"), output.getString("reason"), output);
        }
        return true;
    }

    // 保存当前检测结果并释放独立进程。
    private void finish(Job job, int score, int status, String reason, Bundle output) {
        if (current != job) return;
        // 保存单个来源或线路的检测结果。
        SourceProbeStore.save(job.key, score, status, reason);
        if (output != null) {
            ArrayList<String> routes = output.getStringArrayList("routes");
            ArrayList<Integer> scores = output.getIntegerArrayList("routeScores");
            if (routes != null && scores != null && routes.size() == scores.size()) {
                for (int index = 0; index < routes.size(); index++) {
                    if (scores.get(index) < 0) continue;
                    // 根据播放地址定位线路检测记录。
                    String key = SourceProbeStore.lineKey(routes.get(index));
                    // 保存单个来源或线路的检测结果。
                    SourceProbeStore.save(key, scores.get(index), scores.get(index) > 0 ? SourceProbeStore.AVAILABLE : SourceProbeStore.FAILED, "");
                }
            }
        }
        SpiderDebug.log("source-probe", "source=%s status=%d score=%d reason=%s", job.site != null ? job.site.getKey() : job.live.getName(), status, score, reason);
        // 清除来源的检测中标记。
        SourceProbeStore.complete(job.key);
        // 通知页面刷新来源检测状态。
        RefreshEvent.sourceProbe();
        ServiceConnection old = connection;
        connection = null;
        current = null;
        if (old != null) App.get().unbindService(old);
        boolean remote = pid > 0 && pid != Process.myPid();
        if (remote && (status == SourceProbeStore.TIMEOUT || status == SourceProbeStore.INCOMPLETE)) Process.killProcess(pid);
        pid = 0;
        cooling = remote;
        handler.postDelayed(() -> {
            cooling = false;
            // 安排下一个未完成的隔离检测。
            next();
        }, remote ? RESTART_DELAY_MS : 0);
    }
}
