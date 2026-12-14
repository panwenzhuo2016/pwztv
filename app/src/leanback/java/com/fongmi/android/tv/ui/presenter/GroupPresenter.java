package com.fongmi.android.tv.ui.presenter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.leanback.widget.Presenter;

import com.fongmi.android.tv.bean.Group;
import com.fongmi.android.tv.databinding.TvAdapterGroupBinding;

public class GroupPresenter extends Presenter {

    private final OnClickListener listener;

    public GroupPresenter(OnClickListener listener) {
        this.listener = listener;
    }

    public interface OnClickListener {
        void onItemClick(Group item);
    }

    @NonNull
    @Override
    // 创建电视列表项视图。
    public Presenter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent) {
        // 创建电视列表项视图。
        return new ViewHolder(TvAdapterGroupBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Presenter.ViewHolder viewHolder, Object object) {
        Group item = (Group) object;
        ViewHolder holder = (ViewHolder) viewHolder;
        holder.binding.name.setText(item.getName());
        setOnClickListener(holder, view -> listener.onItemClick(item));
    }

    @Override
    public void onUnbindViewHolder(@NonNull Presenter.ViewHolder viewHolder) {
    }

    public static class ViewHolder extends Presenter.ViewHolder {

        private final TvAdapterGroupBinding binding;

        // 创建电视列表项视图。
        public ViewHolder(@NonNull TvAdapterGroupBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}