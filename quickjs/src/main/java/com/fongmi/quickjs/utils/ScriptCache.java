package com.fongmi.quickjs.utils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

/** 将已验证脚本和待验证更新分开保存。 */
public final class ScriptCache {
    private static final int MAX_SCRIPT = 2 * 1024 * 1024;
    private static final long MAX_TOTAL = 20L * 1024 * 1024;
    private static final int MAX_FILES = 200;
    private static final long REFRESH_MS = 24L * 60 * 60 * 1000;
    private final File directory;
    private final Fetcher fetcher;
    private final Executor executor;
    private final LongSupplier clock;
    private final Set<String> refreshing = ConcurrentHashMap.newKeySet();
    private final Object[] locks = new Object[32];

    public interface Fetcher {
        // 读取受大小和时间限制的远程脚本。
        String fetch(String url) throws IOException;
    }

    // 创建按地址隔离的有限脚本缓存。
    public ScriptCache(File directory, Fetcher fetcher, Executor executor, LongSupplier clock) {
        this.directory = directory;
        this.fetcher = fetcher;
        this.executor = executor;
        this.clock = clock;
        Arrays.setAll(locks, index -> new Object());
    }

    // 优先读取本地脚本并后台准备更新。
    public String fetch(String url) throws IOException {
        // 根据地址取得固定粒度的并发锁。
        synchronized (lock(url)) {
            // 读取可用的脚本文件。
            String candidate = read(file(url, ".pending"));
            if (candidate != null) return candidate;
            File good = file(url, ".js");
            // 读取可用的脚本文件。
            String cached = read(good);
            if (cached != null) {
                if (clock.getAsLong() - good.lastModified() >= REFRESH_MS) {
                    // 后台下载候选版本并等待实际验证。
                    refresh(url);
                }
                return cached;
            }
            // 下载候选脚本并保留旧版本。
            return download(url);
        }
    }

    // 脚本编译运行成功后启用候选版本。
    public void accept(String url, String content) throws IOException {
        // 根据地址取得固定粒度的并发锁。
        synchronized (lock(url)) {
            File pending = file(url, ".pending");
            // 读取可用的脚本文件。
            if (!content.equals(read(pending))) return;
            Files.move(pending.toPath(), file(url, ".js").toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            file(url, ".js").setLastModified(clock.getAsLong());
            // 清理超过容量限制的旧脚本。
            trim(url);
        }
    }

    // 候选版本失败时回退上次成功版本。
    public String fallback(String url, String failed) throws IOException {
        // 根据地址取得固定粒度的并发锁。
        synchronized (lock(url)) {
            File pending = file(url, ".pending");
            // 读取可用的脚本文件。
            if (failed.equals(read(pending))) Files.deleteIfExists(pending.toPath());
            // 读取可用的脚本文件。
            String old = read(file(url, ".js"));
            return old == null || old.equals(failed) ? "" : old;
        }
    }

    // 后台下载候选版本并等待实际验证。
    private void refresh(String url) {
        if (!refreshing.add(url)) return;
        executor.execute(() -> {
            try {
                // 根据地址取得固定粒度的并发锁。
                synchronized (lock(url)) {
                    // 下载候选脚本并保留旧版本。
                    download(url);
                }
            } catch (IOException | RuntimeException error) {
                System.err.println("ScriptCache refresh failed: " + error.getClass().getSimpleName());
            } finally {
                refreshing.remove(url);
            }
        });
    }

    // 下载候选脚本并保留旧版本。
    private String download(String url) throws IOException {
        // 读取受大小和时间限制的远程脚本。
        String content = fetcher.fetch(url);
        byte[] data = content == null ? new byte[0] : content.getBytes(StandardCharsets.UTF_8);
        String beginning = content == null ? "" : content.trim().toLowerCase(Locale.ROOT);
        if (data.length == 0 || data.length > MAX_SCRIPT || beginning.startsWith("<!doctype html") || beginning.startsWith("<html")) throw new IOException("Invalid script response");
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) throw new IOException("Script cache unavailable");
        File temporary = File.createTempFile("script-", ".tmp", directory);
        try {
            Files.write(temporary.toPath(), data);
            Files.move(temporary.toPath(), file(url, ".pending").toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            // 清理超过容量限制的旧脚本。
            trim(url);
            return content;
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    // 读取可用的脚本文件。
    private String read(File file) throws IOException {
        if (!file.isFile() || file.length() <= 0 || file.length() > MAX_SCRIPT) return null;
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    // 根据地址取得固定粒度的并发锁。
    private Object lock(String url) {
        return locks[(url.hashCode() & Integer.MAX_VALUE) % locks.length];
    }

    // 使用完整地址摘要定位本地脚本。
    private File file(String url, String suffix) throws IOException {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder(64);
            for (byte value : hash) name.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            return new File(directory, name + suffix);
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("SHA-256 unavailable", error);
        }
    }

    // 清理超过容量限制的旧脚本。
    private synchronized void trim(String url) throws IOException {
        File protectedGood = file(url, ".js");
        File protectedPending = file(url, ".pending");
        File[] files = directory.listFiles(file -> file.isFile() && (file.getName().endsWith(".js") || file.getName().endsWith(".pending")));
        if (files == null) return;
        long total = 0;
        for (File file : files) total += file.length();
        if (total <= MAX_TOTAL && files.length <= MAX_FILES) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        int remaining = files.length;
        for (File file : files) {
            if (total <= MAX_TOTAL && remaining <= MAX_FILES) break;
            if (file.equals(protectedGood) || file.equals(protectedPending)) continue;
            if (file.getName().endsWith(".js") && new File(directory, file.getName().substring(0, file.getName().length() - 3) + ".pending").isFile()) continue;
            long size = file.length();
            if (file.delete()) { total -= size; remaining--; }
        }
    }
}
