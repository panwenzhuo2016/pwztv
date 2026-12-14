package com.fongmi.android.tv.ui.presenter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.leanback.widget.Presenter;

import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.TvAdapterVodListBinding;
import com.fongmi.android.tv.databinding.TvAdapterVodOvalBinding;
import com.fongmi.android.tv.databinding.TvAdapterVodRectBinding;
import com.fongmi.android.tv.ui.base.TvBaseVodHolder;
import com.fongmi.android.tv.ui.base.ViewType;
import com.fongmi.android.tv.ui.holder.TvVodListHolder;
import com.fongmi.android.tv.ui.holder.TvVodOvalHolder;
import com.fongmi.android.tv.ui.holder.TvVodRectHolder;

public class VodPresenter extends Presenter {

    private final OnClickListener listener;
    private final Style style;
    private final int[] size;

    public VodPresenter(OnClickListener listener) {
        this(listener, Style.rect());
    }

    public VodPresenter(OnClickListener listener, Style style) {
        this.listener = listener;
        this.style = style;
        // 计算电视端视频卡片尺寸。
        this.size = Product.getSpec(style);
    }

    public interface OnClickListener {

        void onItemClick(Vod item);

        boolean onLongClick(Vod item);
    }

    @NonNull
    @Override
    // 创建电视列表项视图。
    public Presenter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent) {
        return switch (style.getViewType()) {
            // 创建电视列表项视图。
            case ViewType.LIST -> new TvVodListHolder(TvAdapterVodListBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener);
            // 创建电视列表项视图。
            // 设置电视视频卡片尺寸。
            case ViewType.OVAL -> new TvVodOvalHolder(TvAdapterVodOvalBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener).size(size);
            // 创建电视列表项视图。
            // 设置电视视频卡片尺寸。
            default -> new TvVodRectHolder(TvAdapterVodRectBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), listener).size(size);
        };
    }

    @Override
    // 绑定电视列表项内容。
    public void onBindViewHolder(@NonNull Presenter.ViewHolder viewHolder, Object object) {
        ((TvBaseVodHolder) viewHolder).initView((Vod) object);
    }

    @Override
    // 释放电视列表项资源。
    public void onUnbindViewHolder(@NonNull Presenter.ViewHolder viewHolder) {
        ((TvBaseVodHolder) viewHolder).unbind();
    }
}