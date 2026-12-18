package com.fongmi.android.tv.model;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;

import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;

public class SiteTypesTest {
    // 分类匹配保留配置顺序、同名项和筛选条件。
    @Test public void preservesOrderingDuplicatesAndFilters() throws Exception {
        Site site = mock(Site.class);
        Result result = mock(Result.class);
        Class first = mock(Class.class), second = mock(Class.class), third = mock(Class.class);
        when(first.getTypeName()).thenReturn("剧集");
        when(second.getTypeName()).thenReturn("电影");
        when(third.getTypeName()).thenReturn("剧集");
        when(first.getTypeId()).thenReturn("1");
        when(second.getTypeId()).thenReturn("2");
        when(third.getTypeId()).thenReturn("3");
        Filter filter = mock(Filter.class);
        LinkedHashMap<String, List<Filter>> filters = new LinkedHashMap<>();
        filters.put("1", List.of(filter));
        when(result.getTypes()).thenReturn(List.of(first, second, third));
        when(result.getFilters()).thenReturn(filters);
        when(site.getCategories()).thenReturn(List.of("电影", "剧集", "剧集", "未匹配"));
        // 按来源配置整理首页分类和筛选项。
        Method method = SiteViewModel.class.getDeclaredMethod("setTypes", Site.class, Result.class);
        method.setAccessible(true);
        method.invoke(new SiteViewModel(), site, result);
        ArgumentCaptor<List<Class>> selected = ArgumentCaptor.forClass(List.class);
        verify(result).setTypes(selected.capture());
        assertEquals(List.of(second, first, third, first, third), selected.getValue());
        verify(first).setFilters(List.of(filter));
        verify(second, never()).setFilters(any());
        assertThrows(UnsupportedOperationException.class, () -> selected.getValue().add(first));
    }

    // 没有匹配分类时保留原有分类。
    @Test public void retainsOriginalWhenNothingMatches() throws Exception {
        Site site = mock(Site.class);
        Result result = mock(Result.class);
        Class item = mock(Class.class);
        when(item.getTypeName()).thenReturn("电影");
        when(result.getTypes()).thenReturn(List.of(item));
        when(result.getFilters()).thenReturn(new LinkedHashMap<>());
        when(site.getCategories()).thenReturn(List.of("不存在"));
        // 按来源配置整理首页分类和筛选项。
        Method method = SiteViewModel.class.getDeclaredMethod("setTypes", Site.class, Result.class);
        method.setAccessible(true);
        method.invoke(new SiteViewModel(), site, result);
        verify(result, never()).setTypes(any());
    }

    // 未配置分类时只处理筛选条件。
    @Test public void emptyCategoriesKeepOriginalWithoutBuildingIndex() throws Exception {
        Site site = mock(Site.class);
        Result result = mock(Result.class);
        Class item = mock(Class.class);
        when(result.getTypes()).thenReturn(List.of(item));
        when(result.getFilters()).thenReturn(new LinkedHashMap<>());
        when(site.getCategories()).thenReturn(List.of());
        // 按来源配置整理首页分类和筛选项。
        Method method = SiteViewModel.class.getDeclaredMethod("setTypes", Site.class, Result.class);
        method.setAccessible(true);
        method.invoke(new SiteViewModel(), site, result);
        verify(item, never()).getTypeName();
        verify(result, never()).setTypes(any());
    }
}
