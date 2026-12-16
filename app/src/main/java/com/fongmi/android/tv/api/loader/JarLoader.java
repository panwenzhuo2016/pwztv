package com.fongmi.android.tv.api.loader;

import android.content.Context;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.source.SourceHealth;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.crawler.SpiderNull;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Asset;
import com.github.catvod.utils.Path;
import com.github.catvod.utils.Util;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import okhttp3.Request;
import okhttp3.Response;

import dalvik.system.DexClassLoader;

public class JarLoader {

    private static final String BUNDLED_MD5 = "260ed9feb9da3e76147be7ee9e017005";
    private static final String BUNDLED_ASSET = "sources/fan.bin";
    private static final long PLUGIN_TIMEOUT_SECONDS = 12;
    private static final long PLUGIN_COOLDOWN_MS = 15_000;

    private final ConcurrentHashMap<String, DexClassLoader> loaders;
    private final ConcurrentHashMap<String, Method> methods;
    private final ConcurrentHashMap<String, Spider> spiders;
    private final ConcurrentHashMap<String, Object> locks;
    private String recent;

    public JarLoader() {
        loaders = new ConcurrentHashMap<>();
        methods = new ConcurrentHashMap<>();
        spiders = new ConcurrentHashMap<>();
        locks = new ConcurrentHashMap<>();
    }

    public void clear() {
        spiders.values().forEach(Spider::destroy);
        loaders.clear();
        methods.clear();
        spiders.clear();
        locks.clear();
    }

    public void setRecent(String recent) {
        this.recent = recent;
    }

    private void load(String key, File file) {
        if (Thread.interrupted()) return;
        if (!Path.exists(file) || !file.setReadOnly()) return;
        String cachePath = Path.jar().getAbsolutePath();
        DexClassLoader loader = new DexClassLoader(file.getAbsolutePath(), cachePath, cachePath, App.get().getClassLoader());
        invokeInit(loader);
        invokeProxy(key, loader);
        loaders.put(key, loader);
    }

    private void invokeInit(DexClassLoader loader) {
        try {
            Class<?> clz = loader.loadClass("com.github.catvod.spider.Init");
            Method method = clz.getMethod("init", Context.class);
            method.invoke(clz, App.get());
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    private void invokeProxy(String key, DexClassLoader loader) {
        try {
            Class<?> clz = loader.loadClass("com.github.catvod.spider.Proxy");
            Method method = clz.getMethod("proxy", Map.class);
            methods.put(key, method);
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    // 优先加载校验通过的本地插件并安全更新。
    public void parseJar(String key, String jar) {
        if (loaders.containsKey(key)) return;
        if (jar.startsWith("assets")) jar = UrlUtil.convert(jar);
        Object lock = locks.computeIfAbsent(jar.split(";md5;", 2)[0], k -> new Object());
        synchronized (lock) {
            if (loaders.containsKey(key)) return;
            String[] texts = jar.split(";md5;");
            String md5 = texts.length > 1 ? texts[1].trim() : "";
            if (md5.startsWith("http")) {
                // 限时读取远端插件摘要。
                md5 = readChecksum(md5);
                if (md5.isEmpty()) {
                    File old = Path.jar(texts[0]);
                    // 查询可安全回退的上次验证插件。
                    if (JarCache.verified(old)) load(key, old);
                    return;
                }
            }
            jar = texts[0];
            if (jar.startsWith("http")) {
                // 优先读取已验证插件并在更新失败时回退。
                File file = resolveJar(jar, md5);
                if (file != null) load(key, file);
            } else if (jar.startsWith("file")) {
                load(key, Path.local(jar));
            }
        }
    }

    // 限时读取远端插件摘要。
    private String readChecksum(String url) {
        // 冷却结束后允许重新尝试来源。
        if (!SourceHealth.get().available("plugin-checksum:" + url)) return "";
        try (Response response = OkHttp.client().newBuilder().callTimeout(PLUGIN_TIMEOUT_SECONDS, TimeUnit.SECONDS).build()
                .newCall(new Request.Builder().url(url).build()).execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("Checksum response unavailable");
            if (response.body().source().request(1025)) throw new IOException("Checksum response too large");
            String checksum = response.body().source().readUtf8().trim();
            if (!checksum.matches("(?i)[a-f0-9]{32}")) throw new IOException("Invalid plugin checksum");
            // 成功播放后清除对应失败记录。
            SourceHealth.get().success("plugin-checksum:" + url);
            return checksum;
        } catch (IOException | RuntimeException error) {
            SpiderDebug.log("plugin", "checksum unavailable: %s", error.getClass().getSimpleName());
            // 按指定冷却时间记录失败。
            SourceHealth.get().fail("plugin-checksum:" + url, PLUGIN_COOLDOWN_MS);
            return "";
        }
    }

    // 优先读取已验证插件并在更新失败时回退。
    private File resolveJar(String url, String expected) {
        File target = Path.jar(url);
        if (!expected.isEmpty()) {
            // 校验插件结构和指定内容摘要。
            if (JarCache.valid(target, expected)) {
                try {
                    // 保存已验证插件摘要。
                    JarCache.mark(target, expected);
                } catch (IOException error) {
                    SpiderDebug.log("plugin", "verification marker unavailable: %s", error.getClass().getSimpleName());
                }
                return target;
            }
        }
        try {
            // 判断是否使用随包匹配版本的内置插件。
            if (bundled(url, expected)) {
                // 原子保存插件并在失败时保留旧文件。
                JarCache.store(target, Asset.open(BUNDLED_ASSET), expected);
            } else {
                // 冷却结束后允许重新尝试来源。
                if (!SourceHealth.get().available("plugin:" + url)) {
                    // 查询可安全回退的上次验证插件。
                    return JarCache.verified(target) ? target : null;
                }
                try (Response response = OkHttp.client().newBuilder().callTimeout(PLUGIN_TIMEOUT_SECONDS, TimeUnit.SECONDS).build()
                        .newCall(new Request.Builder().url(url).build()).execute()) {
                    if (!response.isSuccessful() || response.body() == null) throw new IOException("Plugin response unavailable");
                    // 原子保存插件并在失败时保留旧文件。
                    JarCache.store(target, response.body().byteStream(), expected);
                }
            }
            // 成功播放后清除对应失败记录。
            SourceHealth.get().success("plugin:" + url);
            return target;
        } catch (IOException | RuntimeException error) {
            SpiderDebug.log("plugin", "update failed: %s", error.getClass().getSimpleName());
            // 按指定冷却时间记录失败。
            SourceHealth.get().fail("plugin:" + url, PLUGIN_COOLDOWN_MS);
            // 校验插件结构和指定内容摘要。
            if (!expected.isEmpty() && JarCache.valid(target, expected)) return target;
            // 查询可安全回退的上次验证插件。
            return JarCache.verified(target) ? target : null;
        }
    }

    // 判断是否使用随包匹配版本的内置插件。
    private boolean bundled(String url, String expected) {
        if (!BUNDLED_MD5.equalsIgnoreCase(expected)) return false;
        return url.equals("https://raw.githubusercontent.com/qist/tvbox/master/jar/fan.txt")
                || url.equals("https://raw.githubusercontent.com/qist/tvbox/refs/heads/master/jar/fan.txt");
    }

    public DexClassLoader dex(String jar) {
        try {
            String jaKey = Util.md5(jar);
            // 优先加载校验通过的本地插件并安全更新。
            parseJar(jaKey, jar);
            return loaders.get(jaKey);
        } catch (Throwable e) {
            e.printStackTrace();
            return null;
        }
    }

    public Spider getSpider(String key, String api, String ext, String jar) {
        String jaKey = Util.md5(jar);
        String spKey = jaKey + key;
        Spider found = spiders.computeIfAbsent(spKey, k -> {
            try {
                // 优先加载校验通过的本地插件并安全更新。
                parseJar(jaKey, jar);
                Spider spider = (Spider) loaders.get(jaKey).loadClass("com.github.catvod.spider." + api.split("csp_")[1]).newInstance();
                spider.siteKey = key;
                spider.init(App.get(), ext);
                return spider;
            } catch (Throwable e) {
                e.printStackTrace();
                return null;
            }
        });
        return found == null ? new SpiderNull() : found;
    }

    public JSONObject jsonExt(String key, LinkedHashMap<String, String> jxs, String url) throws Throwable {
        Class<?> clz = loaders.get(recent).loadClass("com.github.catvod.parser.Json" + key);
        Method method = clz.getMethod("parse", LinkedHashMap.class, String.class);
        return (JSONObject) method.invoke(null, jxs, url);
    }

    public JSONObject jsonExtMix(String flag, String key, String name, LinkedHashMap<String, HashMap<String, String>> jxs, String url) throws Throwable {
        Class<?> clz = loaders.get(recent).loadClass("com.github.catvod.parser.Mix" + key);
        Method method = clz.getMethod("parse", LinkedHashMap.class, String.class, String.class, String.class);
        return (JSONObject) method.invoke(null, jxs, name, flag, url);
    }

    public Object[] proxy(Map<String, String> params) throws Exception {
        Method method = recent != null ? methods.get(recent) : null;
        Object[] result = proxyInvoke(method, params);
        if (result != null) return result;
        return tryOthers(params);
    }

    private Object[] tryOthers(Map<String, String> p) {
        return methods.entrySet().stream().filter(e -> !e.getKey().equals(recent)).map(e -> proxyInvoke(e.getValue(), p)).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private Object[] proxyInvoke(Method method, Map<String, String> params) {
        try {
            return method == null ? null : (Object[]) method.invoke(null, params);
        } catch (Throwable e) {
            e.printStackTrace();
            return null;
        }
    }
}
