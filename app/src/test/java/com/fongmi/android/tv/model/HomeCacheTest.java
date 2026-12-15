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
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class HomeCacheTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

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
}
