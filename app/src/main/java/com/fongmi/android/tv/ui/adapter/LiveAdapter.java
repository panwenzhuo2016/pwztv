package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.source.SourceRating;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.databinding.AdapterLiveBinding;

import java.util.List;

public class LiveAdapter extends RecyclerView.Adapter<LiveAdapter.ViewHolder> {

    private final OnClickListener listener;
    private final List<Live> mItems;
    private boolean action;

    public LiveAdapter(OnClickListener listener) {
        this.listener = listener;
        // 按评分降序排列直播订阅且保留同分顺序。
        this.mItems = SourceRating.orderLives(LiveConfig.get().getLives());
    }

    public interface OnClickListener {

        void onItemClick(Live item);

        void onBootClick(int position, Live item);

        void onPassClick(int position, Live item);

        boolean onBootLongClick(Live item);

        boolean onPassLongClick(Live item);
    }

    public void setAction(boolean action) {
        this.action = action;
    }

    // 返回当前直播源在评分列表中的位置。
    public int homeIndex() {
        return Math.max(0, mItems.indexOf(LiveConfig.get().getHome()));
    }

    // 按最新评分刷新直播来源列表。
    public void refresh() {
        mItems.clear();
        // 按评分降序排列直播订阅且保留同分顺序。
        mItems.addAll(SourceRating.orderLives(LiveConfig.get().getLives()));
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(AdapterLiveBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    // 绑定直播订阅名称及评分。
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Live item = mItems.get(position);
        // 为直播名称追加本机评分。
        holder.binding.text.setText(SourceRating.label(item));
        holder.binding.text.setSelected(item.isActivated());
        holder.binding.text.setActivated(item.isActivated());
        holder.binding.boot.setImageResource(item.getBootIcon());
        holder.binding.pass.setImageResource(item.getPassIcon());
        holder.binding.boot.setVisibility(action ? View.VISIBLE : View.GONE);
        holder.binding.pass.setVisibility(action ? View.VISIBLE : View.GONE);
        holder.binding.text.setOnClickListener(v -> listener.onItemClick(item));
        holder.binding.boot.setOnClickListener(v -> listener.onBootClick(position, item));
        holder.binding.pass.setOnClickListener(v -> listener.onPassClick(position, item));
        holder.binding.boot.setOnLongClickListener(v -> listener.onBootLongClick(item));
        holder.binding.pass.setOnLongClickListener(v -> listener.onPassLongClick(item));
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final AdapterLiveBinding binding;

        public ViewHolder(@NonNull AdapterLiveBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
