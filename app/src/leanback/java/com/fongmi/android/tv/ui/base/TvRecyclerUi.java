package com.fongmi.android.tv.ui.base;

import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.recyclerview.widget.RecyclerView;

public final class TvRecyclerUi {

    // 在电视列表中刷新全部项目。
    public static void notifyItemsChanged(RecyclerView view, ArrayObjectAdapter adapter) {
        view.post(() -> adapter.notifyArrayItemRangeChanged(0, adapter.size()));
    }
}
