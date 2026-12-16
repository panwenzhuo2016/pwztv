package com.fongmi.android.tv.api.loader;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import com.google.gson.JsonParser;

public class JarCacheTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    // 反查随包插件与内置目录声明的版本一致。
    @Test public void bundledPluginMatchesSnapshot() throws Exception {
        File assets = new File("src/main/assets");
        if (!assets.isDirectory()) assets = new File("app/src/main/assets");
        String snapshot = Files.readString(new File(assets, "sources/vod.json").toPath());
        String spider = JsonParser.parseString(snapshot).getAsJsonObject().get("spider").getAsString();
        String expected = spider.substring(spider.indexOf(";md5;") + 5);
        assertEquals("260ed9feb9da3e76147be7ee9e017005", expected);
        // 校验插件结构和指定内容摘要。
        assertTrue(JarCache.valid(new File(assets, "sources/fan.bin"), expected));
    }

    // 反查失败更新不会破坏上次验证成功的插件。
    @Test public void failedUpdateRetainsVerifiedPlugin() throws Exception {
        File target = new File(folder.getRoot(), "plugin.jar");
        // 创建可验证的插件样本。
        byte[] original = plugin("old");
        // 原子保存插件并在失败时保留旧文件。
        JarCache.store(target, new ByteArrayInputStream(original), "");
        // 查询可安全回退的上次验证插件。
        assertTrue(JarCache.verified(target));
        try {
            // 原子保存插件并在失败时保留旧文件。
            JarCache.store(target, new ByteArrayInputStream("bad".getBytes()), "");
            fail("Invalid plugin accepted");
        } catch (IOException expected) {
            assertArrayEquals(original, Files.readAllBytes(target.toPath()));
            // 查询可安全回退的上次验证插件。
            assertTrue(JarCache.verified(target));
        }
        // 创建可验证的插件样本。
        byte[] replacement = plugin("new");
        try {
            // 原子保存插件并在失败时保留旧文件。
            JarCache.store(target, new ByteArrayInputStream(replacement), "00000000000000000000000000000000");
            fail("Mismatched checksum accepted");
        } catch (IOException expected) {
            assertArrayEquals(original, Files.readAllBytes(target.toPath()));
        }
        // 原子保存插件并在失败时保留旧文件。
        JarCache.store(target, new ByteArrayInputStream(replacement), "");
        assertArrayEquals(replacement, Files.readAllBytes(target.toPath()));
        // 查询可安全回退的上次验证插件。
        assertTrue(JarCache.verified(target));
        Files.write(target.toPath(), new byte[]{1, 2, 3});
        // 查询可安全回退的上次验证插件。
        assertFalse(JarCache.verified(target));
    }

    // 创建可验证的插件样本。
    private byte[] plugin(String content) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("classes.dex"));
            zip.write(content.getBytes());
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }
}
