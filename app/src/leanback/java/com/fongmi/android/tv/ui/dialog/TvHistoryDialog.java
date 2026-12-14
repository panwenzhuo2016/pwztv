package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.view.LayoutInflater;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.databinding.TvDialogListBinding;
import com.fongmi.android.tv.impl.ConfigCallback;
import com.fongmi.android.tv.ui.adapter.ConfigAdapter;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class TvHistoryDialog implements ConfigAdapter.OnClickListener {

    private final TvDialogListBinding binding;
    private final ConfigCallback callback;
    private final AlertDialog dialog;
    private ConfigAdapter adapter;
    private boolean readOnly;
    private int type;

    // 创建电视端弹窗。
    public static TvHistoryDialog create(Activity activity) {
        // 创建电视端弹窗。
        return new TvHistoryDialog(activity);
    }

    // 设置电视端配置类型。
    public TvHistoryDialog type(int type) {
        this.type = type;
        return this;
    }

    // 创建电视端弹窗。
    public TvHistoryDialog(Activity activity) {
        this.callback = (ConfigCallback) activity;
        this.binding = TvDialogListBinding.inflate(LayoutInflater.from(activity));
        this.dialog = new MaterialAlertDialogBuilder(activity).setView(binding.getRoot()).create();
    }

    // 启用电视历史只读模式。
    public TvHistoryDialog readOnly() {
        this.readOnly = true;
        return this;
    }

    // 展示电视配置历史列表弹窗。
    public void show() {
        setRecyclerView();
        // 展示非空电视列表并设置统一宽度。
        TvListDialog.show(dialog, adapter.getItemCount());
    }

    private void setRecyclerView() {
        adapter = new ConfigAdapter(this);
        binding.recycler.setItemAnimator(null);
        binding.recycler.setHasFixedSize(false);
        binding.recycler.addItemDecoration(new SpaceItemDecoration(1, 16));
        binding.recycler.setAdapter(adapter.readOnly(readOnly).addAll(type));
    }

    @Override
    public void onTextClick(Config item) {
        callback.setConfig(item);
        dialog.dismiss();
    }

    @Override
    public void onDeleteClick(Config item) {
        if (adapter.remove(item) == 0) dialog.dismiss();
    }
}
