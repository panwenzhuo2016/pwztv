package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.databinding.TvDialogHistoryBinding;
import com.fongmi.android.tv.impl.ConfigCallback;
import com.fongmi.android.tv.ui.adapter.ConfigAdapter;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class TvHistoryDialog implements ConfigAdapter.OnClickListener {

    private final TvDialogHistoryBinding binding;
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
        this.binding = TvDialogHistoryBinding.inflate(LayoutInflater.from(activity));
        this.dialog = new MaterialAlertDialogBuilder(activity).setView(binding.getRoot()).create();
    }

    // 启用电视历史只读模式。
    public TvHistoryDialog readOnly() {
        this.readOnly = true;
        return this;
    }

    public void show() {
        setRecyclerView();
        setDialog();
    }

    private void setRecyclerView() {
        adapter = new ConfigAdapter(this);
        binding.recycler.setItemAnimator(null);
        binding.recycler.setHasFixedSize(false);
        binding.recycler.addItemDecoration(new SpaceItemDecoration(1, 16));
        binding.recycler.setAdapter(adapter.readOnly(readOnly).addAll(type));
    }

    private void setDialog() {
        if (adapter.getItemCount() == 0) return;
        WindowManager.LayoutParams params = dialog.getWindow().getAttributes();
        params.width = (int) (ResUtil.getScreenWidth() * 0.4f);
        dialog.getWindow().setAttributes(params);
        dialog.getWindow().setDimAmount(0);
        dialog.show();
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
