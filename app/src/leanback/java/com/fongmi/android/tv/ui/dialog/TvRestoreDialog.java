package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.view.LayoutInflater;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.databinding.TvDialogListBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.ui.adapter.TvRestoreAdapter;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;

public class TvRestoreDialog implements TvRestoreAdapter.OnClickListener {

    private final TvDialogListBinding binding;
    private final TvRestoreAdapter adapter;
    private final AlertDialog dialog;
    private Callback callback;

    // 创建电视端弹窗。
    public static TvRestoreDialog create(Activity activity) {
        // 创建电视端弹窗。
        return new TvRestoreDialog(activity);
    }

    // 创建电视端弹窗。
    public TvRestoreDialog(Activity activity) {
        this.binding = TvDialogListBinding.inflate(LayoutInflater.from(activity));
        this.dialog = new MaterialAlertDialogBuilder(activity).setView(binding.getRoot()).create();
        // 创建电视备份适配器。
        this.adapter = new TvRestoreAdapter(this);
    }

    // 展示电视备份恢复列表弹窗。
    public void show(Callback callback) {
        this.callback = callback;
        setRecyclerView();
        // 展示非空电视列表并设置统一宽度。
        TvListDialog.show(dialog, adapter.getItemCount());
    }

    private void setRecyclerView() {
        binding.recycler.setAdapter(adapter);
        binding.recycler.setItemAnimator(null);
        binding.recycler.setHasFixedSize(false);
        binding.recycler.addItemDecoration(new SpaceItemDecoration(1, 16));
    }

    @Override
    public void onItemClick(File item) {
        AppDatabase.restore(item, callback);
        dialog.dismiss();
    }

    @Override
    public void onDeleteClick(File item) {
        if (adapter.remove(item) == 0) dialog.dismiss();
    }
}
