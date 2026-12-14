package com.fongmi.android.tv.ui.holder;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.TvAdapterVodOvalBinding;
import com.fongmi.android.tv.ui.base.TvBaseVodHolder;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.ImgUtil;

public class TvVodOvalHolder extends TvBaseVodHolder {

    private final VodPresenter.OnClickListener listener;
    private final TvAdapterVodOvalBinding binding;

    // 创建电视列表项视图。
    public TvVodOvalHolder(@NonNull TvAdapterVodOvalBinding binding, VodPresenter.OnClickListener listener) {
        // 创建电视视频视图容器。
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
    }

    // 设置电视视频卡片尺寸。
    public TvVodOvalHolder size(int[] size) {
        binding.image.getLayoutParams().width = size[0];
        binding.image.getLayoutParams().height = size[1];
        return this;
    }

    @Override
    public void initView(Vod item) {
        binding.name.setText(item.getName());
        binding.name.setVisibility(item.getNameVisible());
        binding.getRoot().setOnClickListener(v -> listener.onItemClick(item));
        binding.getRoot().setOnLongClickListener(v -> listener.onLongClick(item));
        ImgUtil.load(item.getName(), item.getPic(), binding.image);
    }

    @Override
    public void unbind() {
        Glide.with(binding.image).clear(binding.image);
    }
}
