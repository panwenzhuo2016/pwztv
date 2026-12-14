package com.fongmi.android.tv.ui.presenter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.leanback.widget.Presenter;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterHomeHeroBinding;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.ResUtil;

public final class TvHeroPresenter extends Presenter {
    public record Feature(Vod item) {}
    private final VodPresenter.OnClickListener listener;

    // 复用电视端的点播点击和长按操作。
    public TvHeroPresenter(VodPresenter.OnClickListener listener) {
        this.listener = listener;
    }

    // 创建带遥控器焦点描边的精选卡。
    @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent) {
        AdapterHomeHeroBinding binding = AdapterHomeHeroBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        binding.card.setStrokeColor(0xFF75E7CD);
        binding.card.setStrokeWidth(0);
        binding.card.setOnFocusChangeListener((v, focused) -> binding.card.setStrokeWidth(focused ? ResUtil.dp2px(3) : 0));
        return new ViewHolder(binding.getRoot());
    }

    // 在电视精选卡显示片名和播放入口。
    @Override public void onBindViewHolder(@NonNull ViewHolder holder, Object value) {
        AdapterHomeHeroBinding binding = AdapterHomeHeroBinding.bind(holder.view);
        Vod item = ((Feature) value).item();
        binding.title.setText(item.getName());
        binding.subtitle.setText(item.getYear().isEmpty() ? item.getRemarks() : item.getYear() + "  " + item.getRemarks());
        binding.card.setOnClickListener(v -> listener.onItemClick(item));
        binding.card.setOnLongClickListener(v -> listener.onLongClick(item));
        ImgUtil.load(item.getName(), item.getPic(), binding.image);
    }

    // 电视精选卡离屏后释放图片请求。
    @Override public void onUnbindViewHolder(@NonNull ViewHolder holder) {
        AdapterHomeHeroBinding binding = AdapterHomeHeroBinding.bind(holder.view);
        Glide.with(binding.image).clear(binding.image);
    }
}
