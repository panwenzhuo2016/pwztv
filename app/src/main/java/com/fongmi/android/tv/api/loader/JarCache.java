package com.fongmi.android.tv.api.loader;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.zip.ZipFile;

/** 保留经过校验的插件并安全替换文件。 */
public final class JarCache {
    private static final long MAX_BYTES = 16L * 1024 * 1024;
    private static final String VERIFY_SUFFIX = ".verified";

    private JarCache() {}

    // 校验插件结构和指定内容摘要。
    public static boolean valid(File file, String expected) {
        if (file == null || !file.isFile() || file.length() <= 0 || file.length() > MAX_BYTES) return false;
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.getEntry("classes.dex") == null) return false;
            // 计算插件文件摘要。
            return expected == null || expected.isEmpty() || digest(file).equalsIgnoreCase(expected);
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    // 查询可安全回退的上次验证插件。
    public static boolean verified(File file) {
        File marker = new File(file.getPath() + VERIFY_SUFFIX);
        try {
            if (!marker.isFile() || marker.length() > 64) return false;
            String expected = new String(Files.readAllBytes(marker.toPath()), StandardCharsets.US_ASCII).trim();
            // 校验插件结构和指定内容摘要。
            return expected.matches("[a-fA-F0-9]{32}") && valid(file, expected);
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    // 原子保存插件并在失败时保留旧文件。
    public static void store(File target, InputStream input, String expected) throws IOException {
        if (input == null) throw new IOException("Plugin content unavailable");
        File directory = target.getAbsoluteFile().getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) throw new IOException("Plugin directory unavailable");
        File temporary = File.createTempFile("plugin-", ".tmp", directory);
        try {
            try (InputStream source = input; OutputStream output = Files.newOutputStream(temporary.toPath())) {
                byte[] buffer = new byte[16 * 1024];
                long total = 0;
                int count;
                while ((count = source.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("Plugin download interrupted");
                    total += count;
                    if (total > MAX_BYTES) throw new IOException("Plugin too large");
                    output.write(buffer, 0, count);
                }
            }
            // 校验插件结构和指定内容摘要。
            if (!valid(temporary, expected)) throw new IOException("Plugin verification failed");
            // 计算插件文件摘要。
            String digest = digest(temporary);
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            // 保存已验证插件摘要。
            mark(target, digest);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    // 保存已验证插件摘要。
    public static void mark(File target, String digest) throws IOException {
        File marker = new File(target.getPath() + VERIFY_SUFFIX);
        File temporary = File.createTempFile("plugin-marker-", ".tmp", target.getAbsoluteFile().getParentFile());
        try {
            Files.write(temporary.toPath(), digest.getBytes(StandardCharsets.US_ASCII));
            Files.move(temporary.toPath(), marker.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    // 计算插件文件摘要。
    public static String digest(File file) throws IOException {
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            try (InputStream input = new DigestInputStream(Files.newInputStream(file.toPath()), md5)) {
                byte[] buffer = new byte[16 * 1024];
                while (input.read(buffer) != -1) { }
            }
            StringBuilder result = new StringBuilder(32);
            for (byte value : md5.digest()) result.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            return result.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("MD5 unavailable", error);
        }
    }
}
