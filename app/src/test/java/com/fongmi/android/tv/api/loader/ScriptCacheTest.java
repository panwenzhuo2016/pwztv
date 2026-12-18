package com.fongmi.android.tv.api.loader;

import static org.junit.Assert.*;

import com.fongmi.quickjs.utils.ScriptCache;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public class ScriptCacheTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    // 缓存满时错误更新仍可回退旧脚本。
    @Test public void fullCacheKeepsOldVersionUntilCandidateIsAccepted() throws Exception {
        File directory = folder.newFolder("full");
        AtomicLong clock = new AtomicLong(System.currentTimeMillis());
        AtomicReference<String> response = new AtomicReference<>("old");
        List<Runnable> updates = new ArrayList<>();
        // 创建按地址隔离的有限脚本缓存。
        ScriptCache cache = new ScriptCache(directory, url -> response.get(), updates::add, clock::get);
        String url = "https://example.org/source.js";
        // 优先读取本地脚本并后台准备更新。
        assertEquals("old", cache.fetch(url));
        // 脚本编译运行成功后启用候选版本。
        cache.accept(url, "old");
        for (int i = 0; i < 199; i++) Files.write(new File(directory, "filler" + i + ".js").toPath(), "x".getBytes(StandardCharsets.UTF_8));
        clock.addAndGet(25L * 60 * 60 * 1000);
        response.set("bad");
        // 优先读取本地脚本并后台准备更新。
        assertEquals("old", cache.fetch(url));
        updates.remove(0).run();
        assertEquals(200, directory.listFiles().length);
        // 候选版本失败时回退上次成功版本。
        assertEquals("old", cache.fallback(url, "bad"));
    }

    // 反查离线启动和错误更新都保留可用脚本。
    @Test public void offlineAndBadUpdateKeepVerifiedScript() throws Exception {
        File directory = folder.newFolder("scripts");
        AtomicLong clock = new AtomicLong(System.currentTimeMillis());
        AtomicReference<String> response = new AtomicReference<>("export default 'old';");
        List<Runnable> updates = new ArrayList<>();
        // 创建按地址隔离的有限脚本缓存。
        ScriptCache cache = new ScriptCache(directory, url -> {
            if (response.get() == null) throw new IOException("offline");
            return response.get();
        }, updates::add, clock::get);
        String url = "https://example.org/source.js?version=1";
        // 优先读取本地脚本并后台准备更新。
        assertEquals("export default 'old';", cache.fetch(url));
        // 脚本编译运行成功后启用候选版本。
        cache.accept(url, "export default 'old';");
        response.set(null);
        clock.addAndGet(25L * 60 * 60 * 1000);
        // 优先读取本地脚本并后台准备更新。
        assertEquals("export default 'old';", cache.fetch(url));
        assertEquals(1, updates.size());
        updates.remove(0).run();
        // 创建按地址隔离的有限脚本缓存。
        ScriptCache restarted = new ScriptCache(directory, value -> { throw new IOException("offline"); }, updates::add, clock::get);
        // 优先读取本地脚本并后台准备更新。
        assertEquals("export default 'old';", restarted.fetch(url));
        response.set("invalid candidate");
        updates.clear();
        // 优先读取本地脚本并后台准备更新。
        assertEquals("export default 'old';", cache.fetch(url));
        updates.remove(0).run();
        // 优先读取本地脚本并后台准备更新。
        assertEquals("invalid candidate", cache.fetch(url));
        // 候选版本失败时回退上次成功版本。
        assertEquals("export default 'old';", cache.fallback(url, "invalid candidate"));
        // 优先读取本地脚本并后台准备更新。
        assertEquals("export default 'old';", cache.fetch(url));
    }

    // 校验完整地址隔离并拒绝网页错误响应。
    @Test public void urlsRemainSeparateAndHtmlDoesNotReplaceCache() throws Exception {
        File directory = folder.newFolder("isolation");
        AtomicReference<String> response = new AtomicReference<>("export default 1;");
        // 创建按地址隔离的有限脚本缓存。
        ScriptCache cache = new ScriptCache(directory, url -> response.get(), Runnable::run, System::currentTimeMillis);
        String first = "https://example.org/source.js?key=first";
        String second = "https://example.org/source.js?key=second";
        // 优先读取本地脚本并后台准备更新。
        assertEquals("export default 1;", cache.fetch(first));
        // 脚本编译运行成功后启用候选版本。
        cache.accept(first, "export default 1;");
        response.set("<!DOCTYPE html><html>error</html>");
        try {
            // 优先读取本地脚本并后台准备更新。
            cache.fetch(second);
            fail("HTML response accepted");
        } catch (IOException expected) {
            // 优先读取本地脚本并后台准备更新。
            assertEquals("export default 1;", cache.fetch(first));
        }
        response.set("export default 2;");
        // 优先读取本地脚本并后台准备更新。
        assertEquals("export default 2;", cache.fetch(second));
        // 脚本编译运行成功后启用候选版本。
        cache.accept(second, "export default 2;");
        // 优先读取本地脚本并后台准备更新。
        assertEquals("export default 1;", cache.fetch(first));
    }
}
