package com.fongmi.android.tv.api.source;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.os.Build;
import android.webkit.WebView;

import androidx.collection.ArrayMap;

import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Channel;
import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Setting;
import com.fongmi.android.tv.api.LiveParser;
import com.fongmi.android.tv.model.SiteViewModel;
import com.github.catvod.crawler.Spider;
import com.github.catvod.net.OkHttp;
import com.github.catvod.bean.Doh;
import com.github.catvod.bean.Header;
import com.github.catvod.bean.Proxy;
import com.github.catvod.utils.Json;
import com.github.catvod.utils.Trans;
import com.google.gson.reflect.TypeToken;
import com.google.gson.JsonParser;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.Response;

public final class SourceProbeService extends Service {
    private static final long EXIT_DELAY_MS = 500;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Messenger messenger = new Messenger(new Handler(Looper.getMainLooper(), this::receive));

    static final class LiveSample {
        final String url;
        final Map<String, String> headers;

        // 保存直播线路及其独立请求头。
        LiveSample(String url, Map<String, String> headers) {
            this.url = url;
            this.headers = headers;
        }
    }

    // 防止插件检测改写主进程的用户设置。
    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) WebView.setDataDirectorySuffix("source_probe");
        // 将检测进程的设置写入隔离到内存。
        App.get().isolateProbePreferences();
    }

    // 向主进程提供独立的检测入口。
    @Override public IBinder onBind(Intent intent) { return messenger.getBinder(); }

    // 接收检测请求并先返回隔离进程标识。
    private boolean receive(Message message) {
        Messenger reply = message.replyTo;
        int id = message.arg1;
        Bundle input = message.getData();
        // 把检测进度发送回发起进程。
        send(reply, 1, id, Process.myPid(), null);
        worker.execute(() -> {
            Bundle output;
            try {
                // 应用当前配置的网络规则和用户 DNS。
                configureNetwork(input.getString("network", "{}"));
                // 根据来源类型执行实际检测。
                output = input.containsKey("site_json") ? probeVod(App.gson().fromJson(input.getString("site_json"), Site.class)) : probeLive(input);
            } catch (Exception | LinkageError error) {
                String reason = error.getClass().getSimpleName();
                if (error.getMessage() != null && error.getMessage().matches("HTTP [0-9]{3}")) reason = error.getMessage();
                // 生成可保存的检测状态。
                output = result(0, SourceProbeStore.FAILED, reason);
            }
            // 把检测进度发送回发起进程。
            send(reply, 2, id, Process.myPid(), output);
            // 等待主进程解绑后结束隔离进程。
            new Handler(Looper.getMainLooper()).postDelayed(() -> Process.killProcess(Process.myPid()), EXIT_DELAY_MS);
        });
        return true;
    }

    // 应用当前配置的网络规则和用户 DNS。
    private void configureNetwork(String raw) {
        JsonObject config = JsonParser.parseString(raw).getAsJsonObject();
        OkHttp.responseInterceptor().addAll(Header.arrayFrom(config.get("headers")));
        List<Proxy> proxies = Proxy.arrayFrom(config.get("proxy"));
        OkHttp.authenticator().addAll(proxies);
        OkHttp.selector().addAll(proxies);
        OkHttp.dns().addAll(Json.safeListString(config, "hosts"));
        OkHttp.dns().setDoh(Doh.objectFrom(Setting.getDoh()));
    }

    // 把检测进度发送回发起进程。
    private static void send(Messenger reply, int what, int id, int pid, Bundle data) {
        try {
            Message message = Message.obtain(null, what, id, pid);
            if (data != null) message.setData(data);
            reply.send(message);
        } catch (RemoteException error) {
            android.util.Log.w("SourceProbe", "probe client disconnected", error);
        }
    }

    // 生成可保存的检测状态。
    private static Bundle result(int score, int status, String reason) {
        Bundle data = new Bundle();
        data.putInt("score", score);
        data.putInt("status", status);
        data.putString("reason", reason);
        return data;
    }

    // 检查首页和搜索，使用来源自己的影片作为搜索样本。
    private Bundle probeVod(Site site) throws Exception {
        if (site == null || site.getKey().isEmpty()) return result(0, SourceProbeStore.FAILED, "InvalidSource");
        SiteViewModel model = new SiteViewModel();
        Spider spider = site.getType() == 3 ? site.recent().spider() : null;
        Result home = Result.empty();
        Exception homeError = null;
        if (spider != null) {
            try {
                // 校验来源响应后解析影片列表。
                home = parse(site.getType(), spider.homeVideoContent(), true);
            } catch (Exception error) {
                homeError = error;
            }
            if (home.getList().isEmpty()) {
                try {
                    // 校验来源响应后解析影片列表。
                    home = parse(site.getType(), spider.homeContent(true), true);
                    homeError = null;
                } catch (Exception error) {
                    homeError = error;
                }
            }
        } else {
            try {
                ArrayMap<String, String> params = new ArrayMap<>();
                params.put("ac", site.getType() == 0 ? "videolist" : "detail");
                // 校验来源响应后解析影片列表。
                home = parse(site.getType(), model.call(site, params), true);
            } catch (Exception error) {
                homeError = error;
            }
        }
        Vod sample = home.getList().stream().filter(item -> !item.getName().isBlank()).findFirst().orElse(null);
        if (site.getSearchable() == 0) {
            if (homeError != null) return result(0, SourceProbeStore.FAILED, homeError.getClass().getSimpleName());
            return result(sample == null ? 20 : 60, SourceProbeStore.NO_SEARCH, "");
        }
        String keyword = sample == null ? "电影" : sample.getName();
        Result searched;
        if (spider != null) {
            // 校验来源响应后解析影片列表。
            searched = parse(site.getType(), spider.searchContent(keyword, false), false);
        } else {
            ArrayMap<String, String> params = new ArrayMap<>();
            params.put("wd", keyword);
            params.put("quick", "false");
            params.put("extend", "");
            // 校验来源响应后解析影片列表。
            searched = parse(site.getType(), model.call(site, params), false);
        }
        if (searched.getList().isEmpty()) return result(sample == null ? 0 : 40, SourceProbeStore.EMPTY, "");
        String query = Trans.t2s(keyword).toLowerCase(Locale.ROOT);
        boolean matches = searched.getList().stream().anyMatch(item -> Trans.t2s(item.getName()).toLowerCase(Locale.ROOT).contains(query));
        return matches ? result(80, SourceProbeStore.AVAILABLE, "") : result(25, SourceProbeStore.MISMATCH, "");
    }

    // 校验来源响应后解析影片列表。
    private Result parse(int type, String text, boolean allowEmpty) {
        if (text == null || text.isBlank()) {
            if (allowEmpty) return Result.empty();
            throw new IllegalArgumentException("Empty response");
        }
        if (type == 0) {
            if (!text.trim().startsWith("<")) throw new IllegalArgumentException("Invalid XML");
        } else if (!JsonParser.parseString(text).isJsonObject()) {
            throw new IllegalArgumentException("Invalid JSON");
        }
        return Result.fromType(type, text);
    }

    // 检查直播清单并抽取两条线路验证媒体数据。
    private Bundle probeLive(Bundle input) throws Exception {
        String url = input.getString("url", "");
        String name = input.getString("name", "");
        String api = input.getString("api", "");
        Map<String, String> headers = App.gson().fromJson(input.getString("headers", "{}"), new TypeToken<Map<String, String>>() {}.getType());
        if (headers == null) headers = new HashMap<>();
        if (url.startsWith("builtin://source/")) {
            String id = url.substring("builtin://source/".length());
            SourceManifest.Entry entry = SourceManifest.get().live.stream().filter(item -> item.id.equals(id)).findFirst().orElse(null);
            if (entry == null) return result(0, SourceProbeStore.FAILED, "MissingSource");
            url = entry.url;
            name = entry.name;
            headers = entry.headers == null ? new HashMap<>() : entry.headers;
        }
        String playlist;
        if (!api.isEmpty()) {
            Live live = new Live(name, url);
            live.setApi(api);
            live.setExt(input.getString("ext", ""));
            live.setJar(input.getString("jar", ""));
            playlist = live.recent().spider().liveContent(url);
        } else {
            if (!url.startsWith("http://") && !url.startsWith("https://")) return result(-1, SourceProbeStore.UNSUPPORTED, "UnsupportedSource");
            // 限制读取字节数并拒绝非成功响应。
            playlist = new String(read(url, 8 * 1024 * 1024, headers), StandardCharsets.UTF_8);
        }
        // 使用直播解析器抽取线路和请求头。
        List<LiveSample> samples = liveSamples(name, url, playlist, headers);
        if (samples.isEmpty()) return result(0, SourceProbeStore.EMPTY, "");
        ArrayList<String> routes = new ArrayList<>();
        ArrayList<Integer> scores = new ArrayList<>();
        int passed = 0, unverified = 0;
        for (LiveSample sample : samples) {
            int valid;
            try {
                // 检测媒体清单或分片的实际内容。
                valid = media(sample.url, 0, sample.headers);
            } catch (Exception error) {
                valid = 0;
            }
            routes.add(sample.url);
            scores.add(valid < 0 ? -1 : valid > 0 ? 80 : 0);
            if (valid > 0) passed++;
            if (valid < 0) unverified++;
        }
        int status = passed > 0 ? SourceProbeStore.AVAILABLE : unverified > 0 ? SourceProbeStore.UNVERIFIED : SourceProbeStore.MEDIA_FAILED;
        Bundle output = result(passed == 0 ? 40 : 60 + 20 * passed / samples.size(), status, "");
        output.putString("source", name);
        output.putStringArrayList("routes", routes);
        output.putIntegerArrayList("routeScores", scores);
        return output;
    }

    // 使用直播解析器抽取线路和请求头。
    static List<LiveSample> liveSamples(String name, String url, String playlist, Map<String, String> headers) {
        Live source = new Live(name, url);
        if (playlist.trim().startsWith("[")) {
            source.getGroups().addAll(Group.arrayFrom(playlist));
        } else {
            StringBuilder prefix = new StringBuilder();
            int routes = 0;
            for (String line : playlist.split("\\r?\\n")) {
                prefix.append(line).append('\n');
                if (!line.startsWith("#") && line.contains("://")) routes++;
                if (routes >= 2) break;
            }
            LiveParser.text(source, prefix.toString());
        }
        List<LiveSample> result = new ArrayList<>();
        for (Group group : source.getGroups()) for (Channel channel : group.getChannel()) {
            for (String route : channel.getUrls()) {
                String address = route.split("\\$", 2)[0];
                if (!address.startsWith("http://") && !address.startsWith("https://")) continue;
                Map<String, String> requestHeaders = new HashMap<>(headers);
                // 获取指定线路自己的播放请求参数。
                requestHeaders.putAll(channel.route(route).getHeaders());
                // 保存直播线路及其独立请求头。
                result.add(new LiveSample(address, requestHeaders));
                if (result.size() == 2) return result;
            }
        }
        return result;
    }

    // 检测媒体清单或分片的实际内容。
    private int media(String url, int depth, Map<String, String> headers) throws Exception {
        if (depth > 3) return -1;
        byte[] body = read(url, 64 * 1024, headers);
        String text = new String(body, StandardCharsets.UTF_8);
        if (text.trim().startsWith("#EXTM3U")) {
            for (String line : text.split("\\r?\\n")) if (line.startsWith("#EXT-X-KEY:") && !line.contains("METHOD=NONE")) return -1;
            HttpUrl base = HttpUrl.parse(url);
            for (String line : text.split("\\r?\\n")) {
                String value = line.trim();
                if (value.isEmpty() || value.startsWith("#")) continue;
                HttpUrl next = base == null ? null : base.resolve(value);
                // 检测媒体清单或分片的实际内容。
                return next == null ? -1 : media(next.toString(), depth + 1, headers);
            }
            return 0;
        }
        if (body.length < 8) return 0;
        String marker = new String(body, 4, 4, StandardCharsets.US_ASCII);
        if (marker.equals("ftyp") || marker.equals("styp") || marker.equals("moof")) return 1;
        for (int i = 0; i < Math.min(188, body.length - 376); i++) if (body[i] == 0x47 && body[i + 188] == 0x47 && body[i + 376] == 0x47) return 1;
        return 0;
    }

    // 限制读取字节数并拒绝非成功响应。
    private byte[] read(String url, int limit, Map<String, String> headers) throws Exception {
        Request.Builder builder = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").header("Range", "bytes=0-" + (limit - 1));
        headers.forEach(builder::header);
        Request request = builder.build();
        try (Response response = OkHttp.client().newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new java.io.IOException("HTTP " + response.code());
            try (InputStream input = response.body().byteStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                while (output.size() < limit) {
                    int count = input.read(buffer, 0, Math.min(buffer.length, limit - output.size()));
                    if (count < 0) break;
                    output.write(buffer, 0, count);
                }
                return output.toByteArray();
            }
        }
    }

    // 释放隔离进程内的检测线程。
    @Override public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
