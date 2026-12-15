package com.fongmi.android.tv.model;

import android.util.AtomicFile;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.source.SourceProbeStore;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.github.catvod.crawler.SpiderDebug;
import com.google.gson.Gson;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

public final class HomeCache {
    private static final long MAX_TOTAL = 48L * 1024 * 1024;
    private static final int MAX_ITEM = 1024 * 1024, MAX_FILES = 500;
    private final File directory;
    private final Gson gson = new Gson();

    private static class Holder {
        // 获取设备上的首页缓存。
        static final HomeCache VALUE = new HomeCache(new File(App.get().getCacheDir(), "home-feed"));
    }

    // 使用独立目录保存有限的首页缓存。
    HomeCache(File directory) { this.directory = directory; }

    // 获取设备上的首页缓存。
    public static HomeCache get() { return Holder.VALUE; }

    // 按来源和分类参数生成独立的缓存键。
    public static String key(Site site, String category, String page, Map<String, String> filters) {
        // 返回当前来源最初配置的扩展内容。
        // 根据指定扩展内容定位点播检测记录。
        String identity = SourceProbeStore.key(site, site.getConfiguredExt()) + "\n" + category + "\n" + page + "\n" + new TreeMap<>(filters);
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString();
    }

    // 读取已缓存的首页或分类内容。
    public synchronized Result read(String key) {
        File file = new File(directory, key + ".json");
        if (!file.isFile() || file.length() > MAX_ITEM) return null;
        try (FileInputStream input = new AtomicFile(file).openRead()) {
            byte[] bytes = new byte[(int) file.length()];
            int offset = 0, count;
            while (offset < bytes.length && (count = input.read(bytes, offset, bytes.length - offset)) > 0) offset += count;
            if (offset != bytes.length) throw new IOException("Incomplete home cache");
            Result result = gson.fromJson(new String(bytes, StandardCharsets.UTF_8), Result.class);
            if (result == null) return null;
            file.setLastModified(System.currentTimeMillis());
            // 过滤分类及影片并保留原分页信息。
            return ContentFilter.apply(result);
        } catch (IOException | RuntimeException error) {
            SpiderDebug.log("home-cache", "key=%s,read=%s", key, error.getClass().getSimpleName());
            return null;
        }
    }

    // 原子保存有效内容并限制磁盘占用。
    public synchronized void write(String key, Result result) {
        if (result == null || result.getList().isEmpty()) return;
        try {
            byte[] bytes = gson.toJson(result).getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_ITEM) {
                SpiderDebug.log("home-cache", "key=%s,write=oversize,bytes=%d", key, bytes.length);
                return;
            }
            if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) throw new IOException("Cannot create home cache");
            AtomicFile atomic = new AtomicFile(new File(directory, key + ".json"));
            FileOutputStream output = atomic.startWrite();
            try {
                output.write(bytes);
                atomic.finishWrite(output);
            } catch (IOException error) {
                atomic.failWrite(output);
                throw error;
            }
            // 淘汰最早访问的缓存文件。
            trim();
        } catch (IOException | RuntimeException error) {
            SpiderDebug.log("home-cache", "key=%s,write=%s", key, error.getClass().getSimpleName());
        }
    }

    // 淘汰最早访问的缓存文件。
    private void trim() {
        File[] files = directory.listFiles(file -> file.isFile() && file.getName().endsWith(".json"));
        if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        long total = 0;
        for (File file : files) total += file.length();
        int remaining = files.length;
        for (File file : files) {
            if (total <= MAX_TOTAL && remaining <= MAX_FILES) break;
            long size = file.length();
            if (file.delete()) { total -= size; remaining--; }
            else SpiderDebug.log("home-cache", "key=%s,evict=failed", file.getName());
        }
    }
}
