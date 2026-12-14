package com.fongmi.android.tv.ui.presenter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.leanback.widget.Presenter;

import com.fongmi.android.tv.bean.Collect;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.databinding.TvAdapterFilterBinding;

public class CollectPresenter extends Presenter {

    @NonNull
    @Override
    // 创建电视列表项视图。
    public Presenter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent) {
        // 创建电视列表项视图。
        return new ViewHolder(TvAdapterFilterBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    // 绑定电视来源名称及评分。
    public void onBindViewHolder(@NonNull Presenter.ViewHolder viewHolder, Object object) {
        Collect item = (Collect) object;
        ViewHolder holder = (ViewHolder) viewHolder;
        // 在来源名称后显示本机样本评分。
        holder.binding.text.setText(SourceRating.label(item.getSite()));
        setOnClickListener(holder, null);
    }

    @Override
    public void onUnbindViewHolder(@NonNull Presenter.ViewHolder viewHolder) {
    }

    public static class ViewHolder extends Presenter.ViewHolder {

        private final TvAdapterFilterBinding binding;

        // 创建电视列表项视图。
        public ViewHolder(@NonNull TvAdapterFilterBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
