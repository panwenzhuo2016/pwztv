package com.fongmi.android.tv.ui.adapter;

import android.app.Activity;

import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Vod;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

public class HomeShelfAdapterTest {
    // 分类编号与历史标识相同时仍保留两行。
    @Test public void historyNamedCategoryDoesNotReplaceWatchHistory() {
        Activity activity = mock(Activity.class);
        when(activity.getString(anyInt())).thenReturn("Recent");
        Class type = mock(Class.class);
        when(type.getTypeId()).thenReturn("history");
        when(type.getTypeName()).thenReturn("History category");
        // 绑定首页横滑片单的导航与加载入口。
        HomeShelfAdapter adapter = spy(new HomeShelfAdapter(activity, mock(VodAdapter.OnClickListener.class), value -> {}, () -> {}));
        doNothing().when(adapter).notifyItemInserted(anyInt());
        // 只更新继续观看并在无记录时移除。
        adapter.history(List.of(mock(History.class)));
        // 追加推荐或分类片单并保留已浏览位置。
        adapter.append(type, List.of(mock(Vod.class)));
        // 返回可见分区数量。
        assertEquals(2, adapter.getItemCount());
    }
}
