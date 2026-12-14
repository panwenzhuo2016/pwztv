package com.fongmi.android.tv.model;

import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.github.catvod.utils.Trans;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class ContentFilterTest {
    // 构造包含名称、类型和标签的来源影片。
    private Vod video(String name, String type, String tag) {
        Vod video = mock(Vod.class);
        when(video.getName()).thenReturn(name);
        when(video.getTypeName()).thenReturn(type);
        when(video.getTag()).thenReturn(tag);
        return video;
    }

    // 同时核对被拦截和保留的分类与影片。
    @Test public void removesExplicitContentAndPreservesOrdinaryTitles() throws Exception {
        Class blocked = mock(Class.class), safe = mock(Class.class), traditional = mock(Class.class);
        when(blocked.getTypeName()).thenReturn("擦边短剧");
        when(traditional.getTypeName()).thenReturn("成人影片");
        when(safe.getTypeName()).thenReturn("家庭伦理");
        // 构造包含名称、类型和标签的来源影片。
        Vod normal = video("成人礼", "剧情片", ""), labelled = video("影片", "擦邊短劇", ""),
                tagged = video("影片二", "剧情片", "色情"), named = video("无码精选", "", ""),
                unrelated = video("Adult Swim", "动漫", "");
        Result result = new Result();
        result.setTypes(List.of(blocked, safe, traditional));
        result.setList(List.of(normal, labelled, tagged, named, unrelated));
        Field page = Result.class.getDeclaredField("pagecount");
        page.setAccessible(true);
        page.set(result, 5);
        // 过滤分类及影片并保留原分页信息。
        assertSame(result, ContentFilter.apply(result));
        assertEquals(List.of(safe), result.getTypes());
        assertEquals(List.of(normal, unrelated), result.getList());
        assertEquals(Integer.valueOf(5), result.getPageCount());
    }

    // 区分精确成人分类与普通标题中的相似词。
    @Test public void normalizesFullWidthAndAvoidsBroadSubstringMatches() {
        // 识别分类和影片字段中的明确成人标记。
        assertTrue(ContentFilter.blocked(" ＰＯＲＮ "));
        // 识别分类和影片字段中的明确成人标记。
        assertTrue(ContentFilter.blocked("成人"));
        // 识别分类和影片字段中的明确成人标记。
        assertFalse(ContentFilter.blocked("成人礼"));
        // 识别分类和影片字段中的明确成人标记。
        assertFalse(ContentFilter.blocked("伦理学入门"));
        // 识别分类和影片字段中的明确成人标记。
        assertFalse(ContentFilter.blocked("伦理片"));
        // 识别分类和影片字段中的明确成人标记。
        assertFalse(ContentFilter.blocked("倫理劇"));
        // 识别分类和影片字段中的明确成人标记。
        assertTrue(ContentFilter.blocked("色情伦理片"));
        // 识别分类和影片字段中的明确成人标记。
        assertFalse(ContentFilter.blocked("Adult Swim"));
        // 识别分类和影片字段中的明确成人标记。
        assertFalse(ContentFilter.blocked("support"));
    }

    // 仅跳过有限数量且来源确认存在后续页的过滤空页。
    @Test public void filteredEmptyPageCanAdvanceWithoutChangingPageCount() throws Exception {
        // 构造包含名称、类型和标签的来源影片。
        Result result = Result.list(List.of(video("影片", "擦边短剧", "")));
        Field page = Result.class.getDeclaredField("pagecount");
        page.setAccessible(true);
        page.set(result, 5);
        // 过滤分类及影片并保留原分页信息。
        ContentFilter.apply(result);
        // 判断当前空页是否由内容过滤产生。
        assertTrue(result.isFilteredOnly());
        assertEquals(Integer.valueOf(5), result.getPageCount());
        // 仅在来源明确有下一页时有限跳过过滤空页。
        assertTrue(ContentFilter.skipPage(result, true, 0));
        // 仅在来源明确有下一页时有限跳过过滤空页。
        assertFalse(ContentFilter.skipPage(result, false, 0));
        // 仅在来源明确有下一页时有限跳过过滤空页。
        assertFalse(ContentFilter.skipPage(result, true, 3));
        page.set(result, 0);
        // 仅在来源明确有下一页时有限跳过过滤空页。
        assertFalse(ContentFilter.skipPage(result, true, 0));
    }

    // 手机和电视分页都不会重复加载被过滤的页面。
    @Test public void filteredPageDoesNotRollBackScroller() throws Exception {
        Result result = new Result();
        // 标记原页有数据但均被内容规则隐藏。
        result.setFilteredOnly(true);
        for (String name : List.of("CustomScroller", "TvCustomScroller")) {
            java.lang.Class<?> type;
            try {
                type = java.lang.Class.forName("com.fongmi.android.tv.ui.custom." + name);
            } catch (ClassNotFoundException missingVariant) {
                continue;
            }
            java.lang.Class<?> callback = java.lang.Class.forName(type.getName() + "$Callback");
            Object scroller = type.getConstructor(callback).newInstance(new Object[]{null});
            assertEquals(2, type.getMethod("addPage").invoke(scroller));
            // 根据来源结果和过滤状态更新分页。
            type.getMethod("endLoading", Result.class).invoke(scroller, result);
            assertEquals(3, type.getMethod("addPage").invoke(scroller));
        }
    }

    // 搜索评分保留原始匹配结果且展示内容已过滤。
    @Test public void searchRatesOriginalResponseButPublishesFilteredResult() throws Exception {
        SiteViewModel model = mock(SiteViewModel.class);
        Site site = mock(Site.class);
        // 构造包含名称、类型和标签的来源影片。
        Vod blocked = video("测试影片", "擦边短剧", "");
        Result result = new Result();
        result.setList(List.of(blocked));
        try (var converter = mockStatic(Trans.class)) {
            converter.when(() -> Trans.t2s(anyString())).thenAnswer(call -> call.getArgument(0));
            SearchTask task = spy(SearchTask.create(model, site, "测试", false));
            doReturn(result).when(task).call();
            // 后台搜索并仅发布本轮有效结果。
            task.run(2).run();
            // 仅在当前搜索轮次发布异步返回结果。
            verify(model).publishSearch(2, result, site, true);
            assertTrue(result.getList().isEmpty());
            // 结束当前来源并更新本轮搜索进度。
            verify(model).finishSearch(2, site, false);
        }
    }
}
