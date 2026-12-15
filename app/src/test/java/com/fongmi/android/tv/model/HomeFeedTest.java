package com.fongmi.android.tv.model;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.utils.ImgUtil;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class HomeFeedTest {
    // 保留原分类并优先展示电影、剧集和综艺。
    @Test public void primaryCategoriesComeBeforeSubgenres() {
        List<Class> types = new ArrayList<>();
        for (String name : List.of("电影", "动作片", "喜剧片", "电视剧", "综艺", "动漫", "纪录片")) {
            Class type = mock(Class.class);
            when(type.getTypeId()).thenReturn(name);
            when(type.getTypeName()).thenReturn(name);
            types.add(type);
        }
        // 优先排列来源已有的大类并保留其余分类。
        List<Class> selected = HomeFeed.categories(types);
        assertEquals(List.of(types.get(0), types.get(3), types.get(4), types.get(5), types.get(1), types.get(2), types.get(6)), selected);
    }

    // 构造带可见名称和海报的影片。
    private Vod video(String id) {
        Vod item = mock(Vod.class);
        when(item.getName()).thenReturn("name" + id);
        when(item.getId()).thenReturn(id);
        when(item.getPic()).thenReturn("poster" + id);
        return item;
    }

    // 反查去重记录并排除功能入口。
    @Test public void excludesActionsFoldersAndSeenItems() {
        // 构造带可见名称和海报的影片。
        Vod action = video("action"), folder = video("dir"), seen = video("seen"), first = video("a"), duplicate = video("a");
        when(action.isAction()).thenReturn(true);
        when(folder.isFolder()).thenReturn(true);
        List<Vod> items = List.of(action, folder, seen, first, duplicate);
        Set<String> ids = new HashSet<>(Set.of("seen"));
        // 选取可直接打开的首张精选海报。
        assertSame(seen, HomeFeed.featured(items));
        // 排除重复影片和不适合横滑的功能入口。
        assertEquals(List.of(first), HomeFeed.unique(items, ids));
        assertEquals(Set.of("a", "seen"), ids);
        // 排除重复影片和不适合横滑的功能入口。
        assertTrue(HomeFeed.unique(items, ids).isEmpty());
    }

    // 验证片单截断不占用后续未展示的影片。
    @Test public void boundedRowsOnlyConsumeVisibleIds() {
        List<Vod> items = new ArrayList<>();
        // 构造带可见名称和海报的影片。
        for (int i = 0; i < 20; i++) items.add(video(Integer.toString(i)));
        Set<String> ids = new HashSet<>();
        // 排除重复影片和不适合横滑的功能入口。
        assertEquals(items.subList(0, 16), HomeFeed.unique(items, ids));
        assertEquals(16, ids.size());
        // 排除重复影片和不适合横滑的功能入口。
        assertEquals(items.subList(16, 20), HomeFeed.unique(items, ids));
    }

    // 每个分类都保留单部影片并继续加载第七类。
    @Test public void singleItemCategoriesContinueBeyondSix() throws Exception {
        SiteViewModel model = mock(SiteViewModel.class);
        Site site = mock(Site.class);
        VodConfig config = mock(VodConfig.class);
        when(config.getHome()).thenReturn(site);
        Result home = mock(Result.class), loaded = mock(Result.class);
        List<Class> types = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Class type = mock(Class.class);
            when(type.getTypeId()).thenReturn("type" + i);
            when(type.getTypeName()).thenReturn("type" + i);
            types.add(type);
        }
        when(home.getTypes()).thenReturn(types);
        // 构造带可见名称和海报的影片。
        Vod item = video("shared");
        when(home.getList()).thenReturn(List.of(item));
        when(loaded.getList()).thenReturn(List.of(item, item));
        // 读取指定来源的分类内容。
        when(model.loadCategory(eq(site), anyString(), eq("1"), eq(true), any())).thenReturn(loaded);
        List<Runnable> tasks = new ArrayList<>(), posts = new ArrayList<>();
        List<String> shown = new ArrayList<>();
        try (var app = mockStatic(App.class); var vod = mockStatic(VodConfig.class);
             var cache = mockStatic(HomeCache.class); var images = mockStatic(ImgUtil.class)) {
            vod.when(VodConfig::get).thenReturn(config);
            cache.when(HomeCache::get).thenReturn(mock(HomeCache.class));
            app.when(() -> App.submit(any(Runnable.class))).thenAnswer(call -> {
                tasks.add(call.getArgument(0));
                return mock(Future.class);
            });
            app.when(() -> App.post(any(Runnable.class))).thenAnswer(call -> posts.add(call.getArgument(0)));
            // 准备当前来源的全部有效分类。
            HomeFeed feed = new HomeFeed(model, site, home, (type, items) -> {
                assertEquals(List.of(item), items);
                shown.add(type.getTypeId());
            });
            for (int i = 0; i < 7; i++) {
                // 接近末行时只请求下一个分类首页。
                feed.next();
                tasks.get(i).run();
                posts.get(i).run();
            }
            assertEquals(List.of("type0", "type1", "type2", "type3", "type4", "type5", "type6"), shown);
            // 换源或退出时取消剩余片单。
            feed.close();
        }
    }

    // 反查单次请求、空分类跳过和换源隔离。
    @Test public void lazyRequestsSkipEmptyRowsAndIgnoreLateResults() throws Exception {
        SiteViewModel model = mock(SiteViewModel.class);
        Site site = mock(Site.class), replacement = mock(Site.class);
        VodConfig config = mock(VodConfig.class);
        when(config.getHome()).thenReturn(site);
        Result home = mock(Result.class), loaded = mock(Result.class);
        List<Class> types = new ArrayList<>();
        for (String id : List.of("empty", "film", "film", "drama", "shows")) {
            Class type = mock(Class.class);
            when(type.getTypeId()).thenReturn(id);
            when(type.getTypeName()).thenReturn(id);
            types.add(type);
        }
        when(home.getTypes()).thenReturn(types);
        // 构造带可见名称和海报的影片。
        Vod first = video("1"), second = video("2"), third = video("3"), fourth = video("4");
        Result supplement = mock(Result.class);
        when(loaded.getList()).thenReturn(List.of(first));
        when(loaded.getPageCount()).thenReturn(2);
        when(supplement.getList()).thenReturn(List.of(first, second, third, fourth));
        // 读取指定来源的分类内容。
        when(model.loadCategory(eq(site), anyString(), eq("2"), eq(true), any())).thenReturn(supplement);
        // 读取指定来源的分类内容。
        when(model.loadCategory(eq(site), anyString(), eq("1"), eq(true), any())).thenReturn(null, loaded, loaded);
        List<Runnable> tasks = new ArrayList<>(), posts = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        try (var app = mockStatic(App.class); var vod = mockStatic(VodConfig.class);
             var cache = mockStatic(HomeCache.class); var images = mockStatic(ImgUtil.class)) {
            vod.when(VodConfig::get).thenReturn(config);
            cache.when(HomeCache::get).thenReturn(mock(HomeCache.class));
            app.when(() -> App.submit(any(Runnable.class))).thenAnswer(call -> {
                tasks.add(call.getArgument(0));
                return mock(Future.class);
            });
            app.when(() -> App.post(any(Runnable.class))).thenAnswer(call -> posts.add(call.getArgument(0)));
            // 准备当前来源的全部有效分类。
            HomeFeed feed = new HomeFeed(model, site, home, (type, items) -> titles.add(type.getTypeId()));
            assertTrue(tasks.isEmpty());
            // 接近末行时只请求下一个分类首页。
            feed.next();
            // 接近末行时只请求下一个分类首页。
            feed.next();
            assertEquals(1, tasks.size());
            tasks.get(0).run();
            posts.get(0).run();
            assertEquals(2, tasks.size());
            tasks.get(1).run();
            posts.get(1).run();
            assertEquals(List.of("film"), titles);
            // 读取指定来源的分类内容。
            verify(model).loadCategory(eq(site), eq("film"), eq("2"), eq(true), any());
            assertEquals(2, tasks.size());
            // 接近末行时只请求下一个分类首页。
            feed.next();
            tasks.get(2).run();
            // 读取指定来源的分类内容。
            verify(model).loadCategory(eq(site), eq("drama"), eq("1"), eq(true), any());
            when(config.getHome()).thenReturn(replacement);
            posts.get(2).run();
            assertEquals(List.of("film"), titles);
            assertEquals(3, tasks.size());
            // 换源或退出时取消剩余片单。
            feed.close();
            when(config.getHome()).thenReturn(site);
            // 接近末行时只请求下一个分类首页。
            feed.next();
            assertEquals(3, tasks.size());
        }
    }
    // 缓存先展示，网络结果更新同一分类。
    @Test public void cachedCategoryAppearsBeforeRefresh() throws Exception {
        Site site = mock(Site.class);
        SiteViewModel model = mock(SiteViewModel.class);
        VodConfig config = mock(VodConfig.class);
        when(config.getHome()).thenReturn(site);
        Class type = mock(Class.class);
        when(type.getTypeId()).thenReturn("movie");
        when(type.getTypeName()).thenReturn("movie");
        Result home = mock(Result.class), cached = mock(Result.class), fresh = mock(Result.class);
        when(home.getTypes()).thenReturn(List.of(type));
        Vod oldItem = video("old"), newItem = video("new");
        when(cached.getList()).thenReturn(List.of(oldItem));
        when(fresh.getList()).thenReturn(List.of(newItem));
        when(cached.getPageCount()).thenReturn(1);
        when(fresh.getPageCount()).thenReturn(1);
        // 读取指定来源的分类内容。
        when(model.loadCategory(eq(site), eq("movie"), eq("1"), eq(true), any())).thenReturn(fresh);
        HomeCache store = mock(HomeCache.class);
        // 读取已缓存的首页或分类内容。
        when(store.read("cached")).thenReturn(cached);
        List<Runnable> tasks = new ArrayList<>(), posts = new ArrayList<>();
        List<List<Vod>> shown = new ArrayList<>();
        try (var app = mockStatic(App.class); var vod = mockStatic(VodConfig.class);
             var cache = mockStatic(HomeCache.class); var images = mockStatic(ImgUtil.class)) {
            vod.when(VodConfig::get).thenReturn(config);
            cache.when(HomeCache::get).thenReturn(store);
            cache.when(() -> HomeCache.key(eq(site), eq("movie"), eq("1"), anyMap())).thenReturn("cached");
            app.when(() -> App.submit(any(Runnable.class))).thenAnswer(call -> { tasks.add(call.getArgument(0)); return mock(Future.class); });
            app.when(() -> App.post(any(Runnable.class))).thenAnswer(call -> posts.add(call.getArgument(0)));
            // 准备当前来源的全部有效分类。
            HomeFeed feed = new HomeFeed(model, site, home, (category, items) -> shown.add(List.copyOf(items)));
            // 接近末行时只请求下一个分类首页。
            feed.next();
            tasks.get(0).run();
            assertEquals(2, posts.size());
            posts.get(0).run();
            assertEquals(List.of(List.of(oldItem)), shown);
            posts.get(1).run();
            assertEquals(List.of(List.of(oldItem), List.of(newItem)), shown);
            // 原子保存有效内容并限制磁盘占用。
            verify(store).write("cached", fresh);
            // 换源或退出时取消剩余片单。
            feed.close();
        }
    }
}
