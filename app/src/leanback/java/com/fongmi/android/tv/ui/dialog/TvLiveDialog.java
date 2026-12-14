package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.databinding.TvDialogLiveBinding;
import com.fongmi.android.tv.impl.LiveCallback;
import com.fongmi.android.tv.ui.adapter.LiveAdapter;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class TvLiveDialog implements LiveAdapter.OnClickListener {

    private final TvDialogLiveBinding binding;
    private final LiveCallback callback;
    private final LiveAdapter adapter;
    private final AlertDialog dialog;

    // 创建电视端弹窗。
    public static TvLiveDialog create(Activity activity) {
        // 创建电视端弹窗。
        return new TvLiveDialog(activity);
    }

    // 创建电视端弹窗。
    private TvLiveDialog(Activity activity) {
        this.adapter = new LiveAdapter(this);
        this.callback = (LiveCallback) activity;
        this.binding = TvDialogLiveBinding.inflate(LayoutInflater.from(activity));
        this.dialog = new MaterialAlertDialogBuilder(activity).setView(binding.getRoot()).setNeutralButton(R.string.source_probe_retest, null).create();
    }

    // 启用电视弹窗操作模式。
    public TvLiveDialog action() {
        adapter.setAction(true);
        return this;
    }

    public void show() {
        setRecyclerView();
        setDialog();
    }

    private void setRecyclerView() {
        binding.recycler.setAdapter(adapter);
        binding.recycler.setHasFixedSize(true);
        binding.recycler.setItemAnimator(null);
        binding.recycler.addItemDecoration(new SpaceItemDecoration(1, 16));
        // 返回当前直播源在评分列表中的位置。
        binding.recycler.post(() -> binding.recycler.scrollToPosition(adapter.homeIndex()));
    }

    private void setDialog() {
        if (adapter.getItemCount() == 0) return;
        WindowManager.LayoutParams params = dialog.getWindow().getAttributes();
        params.width = (int) (ResUtil.getScreenWidth() * 0.4f);
        dialog.getWindow().setAttributes(params);
        dialog.getWindow().setDimAmount(0);
        dialog.show();
        // 配置全源重测并在检测进度变化时刷新列表。
        SourceProbeDialog.bind(dialog, binding.recycler, adapter::refresh);
    }

    @Override
    public void onItemClick(Live item) {
        callback.setLive(item);
        dialog.dismiss();
    }

    @Override
    public void onBootClick(int position, Live item) {
        item.boot(!item.isBoot()).save();
        adapter.notifyItemChanged(position);
    }

    @Override
    public void onPassClick(int position, Live item) {
        item.pass(!item.isPass()).save();
        adapter.notifyItemChanged(position);
    }

    @Override
    public boolean onBootLongClick(Live item) {
        boolean result = !item.isBoot();
        for (Live live : LiveConfig.get().getLives()) live.boot(result).save();
        adapter.notifyItemRangeChanged(0, adapter.getItemCount());
        return true;
    }

    @Override
    public boolean onPassLongClick(Live item) {
        boolean result = !item.isPass();
        for (Live live : LiveConfig.get().getLives()) live.pass(result).save();
        adapter.notifyItemRangeChanged(0, adapter.getItemCount());
        return true;
    }
}
