package com.fongmi.android.tv.ui.adapter;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterHomeShelfBinding;
import com.fongmi.android.tv.databinding.AdapterHomeTileBinding;
import com.fongmi.android.tv.ui.activity.HistoryActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.ResUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class HomeShelfAdapter extends RecyclerView.Adapter<HomeShelfAdapter.Shelf> {
    private record Row(String key, String title, Tiles tiles, Runnable more) {}
    private final List<Row> rows = new ArrayList<>();
    private final Activity activity;
    private final VodAdapter.OnClickListener listener;
    private final Consumer<Class> open;
    private final Runnable next;
    private boolean hasHistory;
    private int categoryCount;

    // 绑定首页横滑片单的导航与加载入口。
    public HomeShelfAdapter(Activity activity, VodAdapter.OnClickListener listener, Consumer<Class> open, Runnable next) {
        this.activity = activity;
        this.listener = listener;
        this.open = open;
        this.next = next;
    }

    // 追加推荐或分类片单并保留已浏览位置。
    public void append(Class type, List<Vod> items) {
        if (items.isEmpty()) return;
        String title = type == null ? activity.getString(R.string.home_latest) : type.getTypeName();
        String key = type == null ? "" : "category:" + type.getTypeId();
        if (type != null) for (Row row : rows) if (key.equals(row.key())) {
            // 更新缓存片单并保留横向滚动位置。
            row.tiles().update(items);
            if (rows.indexOf(row) == rows.size() - 1) next.run();
            return;
        }
        // 绑定当前片单的海报数据。
        boolean featured = type != null && categoryCount++ % 2 == 0;
        rows.add(new Row(key, title, new Tiles(items, featured, title), type == null ? null : () -> open.accept(type)));
        notifyItemInserted(rows.size() - 1);
    }

    // 只更新继续观看并在无记录时移除。
    public void history(List<History> items) {
        if (items.isEmpty()) {
            if (!hasHistory) return;
            rows.remove(0);
            hasHistory = false;
            notifyItemRemoved(0);
            return;
        }
        // 绑定当前片单的海报数据。
        Row row = new Row("history", activity.getString(R.string.home_resume), new Tiles(items, false, ""), () -> HistoryActivity.start(activity));
        if (hasHistory) {
            rows.set(0, row);
            notifyItemChanged(0);
        } else {
            rows.add(0, row);
            hasHistory = true;
            notifyItemInserted(0);
        }
    }

    // 返回可见分区数量。
    @Override public int getItemCount() { return rows.size(); }

    // 创建可横滑的独立分区。
    @NonNull @Override public Shelf onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        // 初始化片单横向布局。
        return new Shelf(AdapterHomeShelfBinding.inflate(LayoutInflater.from(activity), parent, false));
    }

    // 复用同一分区的列表和滚动位置。
    @Override public void onBindViewHolder(@NonNull Shelf holder, int position) {
        Row row = rows.get(position);
        holder.binding.title.setText(row.title());
        holder.binding.all.setVisibility(row.more() == null ? View.GONE : View.VISIBLE);
        holder.binding.all.setOnClickListener(row.more() == null ? null : v -> row.more().run());
        // 绑定当前片单的海报数据。
        if (holder.binding.rail.getAdapter() != row.tiles()) holder.binding.rail.setAdapter(row.tiles());
    }

    // 末行进入屏幕时加载下一类。
    @Override public void onViewAttachedToWindow(@NonNull Shelf holder) {
        if (holder.getBindingAdapterPosition() == rows.size() - 1) next.run();
    }

    static final class Shelf extends RecyclerView.ViewHolder {
        final AdapterHomeShelfBinding binding;

        // 初始化片单横向布局。
        Shelf(AdapterHomeShelfBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            binding.rail.setLayoutManager(new LinearLayoutManager(itemView.getContext(), RecyclerView.HORIZONTAL, false));
        }
    }

    private final class Tiles extends RecyclerView.Adapter<Tile> {
        private List<?> items;
        private final boolean featured;
        private final String category;

        // 绑定当前片单的海报数据。
        Tiles(List<?> items, boolean featured, String category) {
            this.items = items;
            this.featured = featured;
            this.category = category;
        }

        // 更新缓存片单并保留横向滚动位置。
        void update(List<?> items) {
            this.items = items;
            notifyDataSetChanged();
        }

        // 返回片单大小。
        @Override public int getItemCount() { return items.size(); }

        // 区分历史、精选卡与竖版海报。
        @Override public int getItemViewType(int position) { return items.get(position) instanceof History ? 1 : featured ? 2 : 0; }

        // 创建适配当前屏宽的影片卡片。
        @NonNull @Override public Tile onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            // 按设备宽度设置卡片尺寸。
            return new Tile(AdapterHomeTileBinding.inflate(LayoutInflater.from(activity), parent, false), type);
        }

        // 显示影片更新信息或继续观看进度。
        @Override public void onBindViewHolder(@NonNull Tile holder, int position) {
            AdapterHomeTileBinding card = holder.binding;
            Object value = items.get(position);
            String name, pic, tag;
            if (value instanceof History history) {
                name = history.getVodName();
                pic = history.getVodPic();
                tag = history.getVodRemarks();
                long duration = history.getDuration();
                card.progress.setVisibility(duration > 0 ? View.VISIBLE : View.GONE);
                card.progress.setProgress(duration > 0 ? (int) (100.0 * history.getPosition() / duration) : 0);
                card.getRoot().setOnClickListener(v -> VideoActivity.start(activity, history.getSiteKey(), history.getVodId(), name, pic));
            } else {
                Vod video = (Vod) value;
                name = video.getName();
                pic = video.getPic();
                tag = video.getRemarks().isEmpty() ? video.getYear() : video.getRemarks();
                card.getRoot().setOnClickListener(v -> listener.onItemClick(video));
                card.getRoot().setOnLongClickListener(v -> listener.onLongClick(video));
            }
            card.title.setText(name);
            card.tag.setText(tag);
            card.tag.setVisibility(featured || tag == null || tag.isEmpty() ? View.GONE : View.VISIBLE);
            if (featured) {
                card.featureCategory.setText(category);
                card.featureTitle.setText(name);
                card.featureInfo.setText(tag);
            }
            ImgUtil.load(name, pic, card.image);
        }

        // 回收离屏卡片的封面请求。
        @Override public void onViewRecycled(@NonNull Tile holder) {
            // 使用应用上下文清理已回收图片请求。
            ImgUtil.clear(holder.binding.image);
        }
    }

    static final class Tile extends RecyclerView.ViewHolder {
        final AdapterHomeTileBinding binding;

        // 按设备宽度设置卡片尺寸。
        Tile(AdapterHomeTileBinding binding, int type) {
            super(binding.getRoot());
            this.binding = binding;
            int width = itemView.getResources().getConfiguration().screenWidthDp;
            int poster = Math.max(98, Math.min(138, (width - 46) / 3));
            boolean history = type == 1, featured = type == 2;
            int widthDp = featured ? poster * 2 : history ? poster * 3 / 2 : poster;
            itemView.getLayoutParams().width = ResUtil.dp2px(widthDp);
            binding.card.getLayoutParams().height = ResUtil.dp2px(featured ? poster * 6 / 5 : history ? poster * 9 / 10 : poster * 7 / 5);
            if (featured) {
                binding.image.getLayoutParams().width = ResUtil.dp2px(poster * 4 / 5);
                binding.feature.getLayoutParams().width = ResUtil.dp2px(widthDp - poster * 4 / 5);
                binding.feature.setVisibility(View.VISIBLE);
                binding.title.setVisibility(View.GONE);
            }
            binding.progress.setVisibility(View.GONE);
        }
    }
}
