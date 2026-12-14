package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterHomeHeroBinding;
import com.fongmi.android.tv.utils.ImgUtil;

import java.util.List;

public final class HomeHeroAdapter extends RecyclerView.Adapter<HomeHeroAdapter.Holder> {
    private final VodAdapter.OnClickListener listener;
    private Vod item;

    // 为首页推荐卡复用影片点击操作。
    public HomeHeroAdapter(VodAdapter.OnClickListener listener) {
        this.listener = listener;
    }

    // 根据首页影片更新推荐卡。
    public void show(List<Vod> videos) {
        Vod next = null;
        for (Vod video : videos) {
            if (video != null && !video.isAction() && !video.isFolder() && !video.getName().isEmpty() && !video.getPic().isEmpty()) {
                next = video;
                break;
            }
        }
        boolean hadItem = item != null;
        item = next;
        if (hadItem && item == null) notifyItemRemoved(0);
        else if (!hadItem && item != null) notifyItemInserted(0);
        else if (item != null) notifyItemChanged(0);
    }

    // 返回可展示的推荐卡数量。
    @Override public int getItemCount() {
        return item == null ? 0 : 1;
    }

    // 创建首页推荐卡视图。
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        // 保存首页推荐卡视图绑定。
        return new Holder(AdapterHomeHeroBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    // 展示影片封面与详情入口。
    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        Vod video = item;
        String name = video.getName();
        holder.binding.title.setText(name);
        String year = video.getYear(), remark = video.getRemarks();
        String subtitle = year.isEmpty() ? remark : remark.isEmpty() ? year : year + "  ·  " + remark;
        holder.binding.subtitle.setText(subtitle);
        holder.binding.subtitle.setVisibility(subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        holder.binding.card.setOnClickListener(view -> listener.onItemClick(video));
        // 加载封面并允许失败后重新请求。
        ImgUtil.load(name, video.getPic(), holder.binding.image);
    }

    // 回收推荐卡时停止封面加载。
    @Override public void onViewRecycled(@NonNull Holder holder) {
        Glide.with(holder.binding.image).clear(holder.binding.image);
        super.onViewRecycled(holder);
    }

    public static final class Holder extends RecyclerView.ViewHolder {
        final AdapterHomeHeroBinding binding;

        // 保存首页推荐卡视图绑定。
        Holder(AdapterHomeHeroBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
