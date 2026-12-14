package com.fongmi.android.tv.ui.holder;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.databinding.TvAdapterVodRectBinding;
import com.fongmi.android.tv.ui.base.TvBaseVodHolder;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.ImgUtil;

public class TvVodRectHolder extends TvBaseVodHolder {

    private final VodPresenter.OnClickListener listener;
    private final TvAdapterVodRectBinding binding;

    // 创建电视列表项视图。
    public TvVodRectHolder(@NonNull TvAdapterVodRectBinding binding, VodPresenter.OnClickListener listener) {
        // 创建电视视频视图容器。
        super(binding.getRoot());
        this.binding = binding;
        this.listener = listener;
    }

    // 设置电视视频卡片尺寸。
    public TvVodRectHolder size(int[] size) {
        binding.image.getLayoutParams().height = size[1];
        binding.getRoot().getLayoutParams().width = size[0];
        return this;
    }

    @Override
    public void initView(Vod item) {
        binding.name.setText(item.getName());
        binding.year.setText(item.getYear());
        // 在来源名称后显示本机样本评分。
        binding.site.setText(SourceRating.label(item.getSite()));
        binding.remark.setText(item.getRemarks());
        binding.site.setVisibility(item.getSiteVisible());
        binding.year.setVisibility(item.getYearVisible());
        binding.name.setVisibility(item.getNameVisible());
        binding.remark.setVisibility(item.getRemarkVisible());
        binding.getRoot().setOnClickListener(v -> listener.onItemClick(item));
        binding.getRoot().setOnLongClickListener(v -> listener.onLongClick(item));
        ImgUtil.load(item.getName(), item.getPic(), binding.image);
    }

    @Override
    public void unbind() {
        Glide.with(binding.image).clear(binding.image);
    }
}
