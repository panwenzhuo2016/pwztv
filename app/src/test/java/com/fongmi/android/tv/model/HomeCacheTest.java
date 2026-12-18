package com.fongmi.android.tv.model;

import android.text.TextUtils;
import android.util.AtomicFile;

import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.github.catvod.crawler.SpiderDebug;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class HomeCacheTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    // 超限时淘汰最旧文件，未超限时保留全部。
    @Test public void evictsOnlyAfterFileLimit() throws Exception {
        File directory = folder.newFolder("eviction");
        for (int i = 0; i < 500; i++) {
            File file = new File(directory, "item" + i + ".json");
            Files.write(file.toPath(), new byte[]{1});
            assertTrue(file.setLastModified(100000L + i * 2000L));
        }
        // 使用独立目录保存有限的首页缓存。
        HomeCache cache = new HomeCache(directory);
        // 淘汰最早访问的缓存文件。
        java.lang.reflect.Method trim = HomeCache.class.getDeclaredMethod("trim");
        trim.setAccessible(true);
        trim.invoke(cache);
        assertEquals(500, directory.listFiles().length);
        File newest = new File(directory, "new.json");
        Files.write(newest.toPath(), new byte[]{2});
        assertTrue(newest.setLastModified(2000000L));
        // 淘汰最早访问的缓存文件。
        trim.invoke(cache);
        assertEquals(500, directory.listFiles().length);
        assertFalse(new File(directory, "item0.json").exists());
        assertTrue(newest.isFile());
    }

    // 写入后重新读取，并验证来源与参数隔离。
    @Test public void persistsResultsAndSeparatesSourcesAndCategories() throws Exception {
        Site first = mock(Site.class), second = mock(Site.class);
        when(first.getKey()).thenReturn("first");
        when(second.getKey()).thenReturn("second");
        // 按来源和分类参数生成独立的缓存键。
        String firstKey = HomeCache.key(first, "movie", "1", Map.of("year", "2026"));
        // 按来源和分类参数生成独立的缓存键。
        String secondKey = HomeCache.key(second, "movie", "1", Map.of("year", "2026"));
        // 按来源和分类参数生成独立的缓存键。
        String otherPage = HomeCache.key(first, "movie", "2", Map.of("year", "2026"));
        assertNotEquals(firstKey, secondKey);
        assertNotEquals(firstKey, otherPage);
        File directory = folder.newFolder("cache");
        try (MockedStatic<TextUtils> text = mockStatic(TextUtils.class);
             MockedStatic<SpiderDebug> log = mockStatic(SpiderDebug.class);
             MockedConstruction<AtomicFile> files = mockConstruction(AtomicFile.class, (atomic, context) -> {
                 File path = (File) context.arguments().get(0);
                 when(atomic.startWrite()).thenAnswer(call -> new FileOutputStream(path));
                 when(atomic.openRead()).thenAnswer(call -> new FileInputStream(path));
                 doAnswer(call -> { call.<FileOutputStream>getArgument(0).close(); return null; }).when(atomic).finishWrite(any());
             })) {
            text.when(() -> TextUtils.isEmpty(any())).thenAnswer(call -> {
                CharSequence value = call.getArgument(0);
                return value == null || value.length() == 0;
            });
            Vod item = new Vod();
            item.setId("first-id");
            Result result = Result.list(List.of(item));
            // 使用独立目录保存有限的首页缓存。
            HomeCache cache = new HomeCache(directory);
            // 原子保存有效内容并限制磁盘占用。
            cache.write(firstKey, result);
            // 使用独立目录保存有限的首页缓存。
            HomeCache reopened = new HomeCache(directory);
            // 读取已缓存的首页或分类内容。
            assertEquals("first-id", reopened.read(firstKey).getList().get(0).getId());
            // 读取已缓存的首页或分类内容。
            assertNull(reopened.read(secondKey));
            // 读取已缓存的首页或分类内容。
            assertNull(reopened.read(otherPage));
            // 原子保存有效内容并限制磁盘占用。
            reopened.write(firstKey, Result.empty());
            // 读取已缓存的首页或分类内容。
            assertEquals("first-id", reopened.read(firstKey).getList().get(0).getId());
        }
    }
    // 来源扩展加载后变化时缓存仍归属原配置。
    @Test public void changingRuntimeExtensionKeepsOriginalCacheIdentity() {
        try (MockedStatic<TextUtils> text = mockStatic(TextUtils.class)) {
            text.when(() -> TextUtils.isEmpty(any())).thenAnswer(call -> {
                CharSequence value = call.getArgument(0);
                return value == null || value.length() == 0;
            });
            Site site = new Site();
            site.setKey("source");
            // 保留配置原值并允许加载后更新扩展内容。
            site.setExt("https://example.org/config");
            // 按来源和分类参数生成独立的缓存键。
            String before = HomeCache.key(site, "home", "", Map.of());
            // 保留配置原值并允许加载后更新扩展内容。
            site.setExt("loaded configuration body");
            // 按来源和分类参数生成独立的缓存键。
            assertEquals(before, HomeCache.key(site, "home", "", Map.of()));
            Site other = new Site();
            other.setKey("source");
            // 保留配置原值并允许加载后更新扩展内容。
            other.setExt("https://other.example/config");
            // 按来源和分类参数生成独立的缓存键。
            assertNotEquals(before, HomeCache.key(other, "home", "", Map.of()));
        }
    }
    // 空筛选键不阻断首页片单加载。
    @Test public void nullableFilterKeyHasStableCacheIdentity() {
        Site site = mock(Site.class);
        when(site.getKey()).thenReturn("source");
        HashMap<String, String> filters = new HashMap<>();
        filters.put(null, "value");
        // 按来源和分类参数生成独立的缓存键。
        String first = HomeCache.key(site, "movie", "1", filters);
        // 按来源和分类参数生成独立的缓存键。
        assertEquals(first, HomeCache.key(site, "movie", "1", filters));
    }
    // 异常缓存身份不会影响后续来源请求。
    @Test public void invalidSourceIdentityDisablesOnlyCaching() throws Exception {
        Site site = mock(Site.class);
        when(site.getKey()).thenReturn("source");
        HashMap<String, String> headers = new HashMap<>();
        headers.put(null, "header");
        when(site.getHeader()).thenReturn(headers);
        try (MockedStatic<SpiderDebug> log = mockStatic(SpiderDebug.class)) {
            // 按来源和分类参数生成独立的缓存键。
            String key = HomeCache.key(site, "home", "", Map.of());
            assertNull(key);
            // 使用独立目录保存有限的首页缓存。
            HomeCache cache = new HomeCache(folder.newFolder("invalid"));
            // 读取已缓存的首页或分类内容。
            assertNull(cache.read(key));
            // 原子保存有效内容并限制磁盘占用。
            cache.write(key, Result.empty());
        }
    }
    // 过大内容写入失败后仍可读到旧缓存。
    @Test public void oversizedResultKeepsPreviousCache() throws Exception {
        File directory = folder.newFolder("bounded");
        try (MockedStatic<TextUtils> text = mockStatic(TextUtils.class);
             MockedStatic<SpiderDebug> log = mockStatic(SpiderDebug.class);
             MockedConstruction<AtomicFile> files = mockConstruction(AtomicFile.class, (atomic, context) -> {
                 File path = (File) context.arguments().get(0);
                 File backup = new File(path.getPath() + ".backup-test");
                 when(atomic.startWrite()).thenAnswer(call -> {
                     if (path.isFile()) Files.copy(path.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
                     return new FileOutputStream(path);
                 });
                 when(atomic.openRead()).thenAnswer(call -> new FileInputStream(path));
                 doAnswer(call -> { call.<FileOutputStream>getArgument(0).close(); Files.deleteIfExists(backup.toPath()); return null; }).when(atomic).finishWrite(any());
                 doAnswer(call -> {
                     call.<FileOutputStream>getArgument(0).close();
                     if (backup.isFile()) Files.move(backup.toPath(), path.toPath(), StandardCopyOption.REPLACE_EXISTING);
                     else Files.deleteIfExists(path.toPath());
                     return null;
                 }).when(atomic).failWrite(any());
             })) {
            text.when(() -> TextUtils.isEmpty(any())).thenAnswer(call -> {
                CharSequence value = call.getArgument(0);
                return value == null || value.length() == 0;
            });
            // 使用独立目录保存有限的首页缓存。
            HomeCache cache = new HomeCache(directory);
            Vod old = new Vod();
            old.setId("saved");
            // 原子保存有效内容并限制磁盘占用。
            cache.write("entry", Result.list(List.of(old)));
            Vod huge = new Vod();
            huge.setId("x".repeat(2 * 1024 * 1024));
            // 原子保存有效内容并限制磁盘占用。
            cache.write("entry", Result.list(List.of(huge)));
            // 读取已缓存的首页或分类内容。
            assertEquals("saved", cache.read("entry").getList().get(0).getId());
        }
    }
    // 含分隔符的不同筛选条件不会共用缓存。
    @Test public void filterValuesCannotCollideWithOtherFilterMaps() {
        Site site = mock(Site.class);
        when(site.getKey()).thenReturn("source");
        // 按来源和分类参数生成独立的缓存键。
        String first = HomeCache.key(site, "movie", "1", Map.of("a", "b, c=d"));
        // 按来源和分类参数生成独立的缓存键。
        String second = HomeCache.key(site, "movie", "1", Map.of("a", "b", "c", "d"));
        assertNotEquals(first, second);
    }
    // 内容一致时摘要相同，变化时摘要不同。
    @Test public void fingerprintDetectsHomeContentChanges() throws Exception {
        // 使用独立目录保存有限的首页缓存。
        HomeCache cache = new HomeCache(folder.newFolder("fingerprint"));
        Vod first = new Vod(), same = new Vod(), changed = new Vod();
        first.setId("one");
        same.setId("one");
        changed.setId("two");
        // 为首页结果生成有大小上限的内容摘要。
        byte[] original = cache.fingerprint(Result.list(List.of(first)));
        // 为首页结果生成有大小上限的内容摘要。
        assertArrayEquals(original, cache.fingerprint(Result.list(List.of(same))));
        // 为首页结果生成有大小上限的内容摘要。
        assertFalse(java.util.Arrays.equals(original, cache.fingerprint(Result.list(List.of(changed)))));
    }
}
