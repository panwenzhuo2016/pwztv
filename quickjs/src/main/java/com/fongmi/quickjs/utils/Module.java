package com.fongmi.quickjs.utils;

import android.text.TextUtils;
import android.util.LruCache;
import android.util.Log;

import com.github.catvod.Init;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Asset;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.Request;
import okhttp3.Response;

public class Module {

    private final LruCache<String, String> cache;
    private static final int MAX_SIZE = 50;
    private static final int MAX_SCRIPT = 2 * 1024 * 1024;
    private static final long TIMEOUT_SECONDS = 8;
    private final ExecutorService updates = Executors.newFixedThreadPool(2);
    private volatile ScriptCache scripts;

    private static class Loader {
        static volatile Module INSTANCE = new Module();
    }

    public static Module get() {
        return Loader.INSTANCE;
    }

    public Module() {
        cache = new LruCache<>(MAX_SIZE);
    }

    // 优先使用已验证脚本并异步检查更新。
    public String fetch(String name) {
        String content = cache.get(name);
        if (!TextUtils.isEmpty(content)) return content;
        if (name.startsWith("http")) {
            try {
                // 获取设备上的有限脚本缓存。
                // 优先读取本地脚本并后台准备更新。
                content = scripts().fetch(name);
                if (!TextUtils.isEmpty(content)) cache.put(name, content);
            } catch (IOException | RuntimeException error) {
                Log.w("ScriptCache", "fetch failed: " + error.getClass().getSimpleName());
                return "";
            }
        }
        else if (name.startsWith("assets")) cache.put(name, content = Asset.read(name));
        else if (name.startsWith("lib/")) cache.put(name, content = Asset.read("js/" + name));
        return content == null ? "" : content;
    }

    // 脚本编译运行成功后保存可回退版本。
    public void accept(String name, String content) {
        if (!name.startsWith("http")) return;
        try {
            // 获取设备上的有限脚本缓存。
            // 脚本编译运行成功后启用候选版本。
            scripts().accept(name, content);
        } catch (IOException | RuntimeException error) {
            Log.w("ScriptCache", "accept failed: " + error.getClass().getSimpleName());
        }
    }

    // 候选脚本失败时恢复上次成功版本。
    public String fallback(String name, String failed) {
        if (!name.startsWith("http")) return "";
        try {
            // 获取设备上的有限脚本缓存。
            // 候选版本失败时回退上次成功版本。
            String previous = scripts().fallback(name, failed);
            cache.remove(name);
            if (!TextUtils.isEmpty(previous)) cache.put(name, previous);
            return previous;
        } catch (IOException | RuntimeException error) {
            Log.w("ScriptCache", "fallback failed: " + error.getClass().getSimpleName());
            return "";
        }
    }

    // 获取设备上的有限脚本缓存。
    private synchronized ScriptCache scripts() {
        if (scripts == null) {
            // 创建按地址隔离的有限脚本缓存。
            scripts = new ScriptCache(new File(Init.context().getFilesDir(), "js-scripts"), this::download, updates, System::currentTimeMillis);
        }
        return scripts;
    }

    // 读取受大小和时间限制的远程脚本。
    private String download(String url) throws IOException {
        try (Response response = OkHttp.client().newBuilder().callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).build()
                .newCall(new Request.Builder().url(url).build()).execute()) {
            if (!response.isSuccessful() || response.body() == null || response.body().contentLength() > MAX_SCRIPT) throw new IOException("Script response unavailable");
            try (InputStream input = response.body().byteStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] block = new byte[8192];
                int count;
                while ((count = input.read(block)) != -1) {
                    if (bytes.size() + count > MAX_SCRIPT) throw new IOException("Script too large");
                    bytes.write(block, 0, count);
                }
                return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
            }
        }
    }

    public void clear() {
        cache.evictAll();
    }
}
