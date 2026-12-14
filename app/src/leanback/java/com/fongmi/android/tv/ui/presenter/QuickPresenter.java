package com.fongmi.android.tv.ui.presenter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.leanback.widget.Presenter;

import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.databinding.TvAdapterQuickBinding;
import com.fongmi.android.tv.utils.ResUtil;

public class QuickPresenter extends Presenter {

    private final OnClickListener listener;
    private int width;

    public QuickPresenter(OnClickListener listener) {
        this.listener = listener;
        setLayoutSize();
    }

    public interface OnClickListener {

        void onItemClick(Vod item);
    }

    private void setLayoutSize() {
        int space = ResUtil.dp2px(24) + ResUtil.dp2px(32);
        int base = ResUtil.getScreenWidth() - space;
        width = base / 4;
    }

    @NonNull
    @Override
    // 创建电视列表项视图。
    public Presenter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent) {
        // 创建电视列表项视图。
        ViewHolder holder = new ViewHolder(TvAdapterQuickBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        holder.binding.getRoot().getLayoutParams().width = width;
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull Presenter.ViewHolder viewHolder, Object object) {
        Vod item = (Vod) object;
        ViewHolder holder = (ViewHolder) viewHolder;
        holder.binding.name.setText(item.getName());
        // 在来源名称后显示本机样本评分。
        holder.binding.site.setText(SourceRating.label(item.getSite()));
        holder.binding.remark.setText(item.getRemarks());
        setOnClickListener(holder, view -> listener.onItemClick(item));
    }

    @Override
    public void onUnbindViewHolder(@NonNull Presenter.ViewHolder viewHolder) {
    }

    public static class ViewHolder extends Presenter.ViewHolder {

        private final TvAdapterQuickBinding binding;

        // 创建电视列表项视图。
        public ViewHolder(@NonNull TvAdapterQuickBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
