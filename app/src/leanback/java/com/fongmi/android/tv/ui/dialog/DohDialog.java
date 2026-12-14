package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.view.LayoutInflater;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.databinding.DialogDohBinding;
import com.fongmi.android.tv.impl.DohCallback;
import com.fongmi.android.tv.ui.adapter.DohAdapter;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.github.catvod.bean.Doh;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class DohDialog implements DohAdapter.OnClickListener {

    private final DialogDohBinding binding;
    private final DohCallback callback;
    private final AlertDialog dialog;
    private final DohAdapter adapter;

    public static DohDialog create(Activity activity) {
        return new DohDialog(activity);
    }

    public DohDialog index(int index) {
        adapter.setSelect(index);
        return this;
    }

    public DohDialog(Activity activity) {
        this.callback = (DohCallback) activity;
        this.binding = DialogDohBinding.inflate(LayoutInflater.from(activity));
        this.dialog = new MaterialAlertDialogBuilder(activity).setView(binding.getRoot()).create();
        this.adapter = new DohAdapter(this);
    }

    // 展示电视域名解析列表弹窗。
    public void show() {
        setRecyclerView();
        // 展示非空电视列表并设置统一宽度。
        TvListDialog.show(dialog, adapter.getItemCount());
    }

    private void setRecyclerView() {
        binding.recycler.setAdapter(adapter);
        binding.recycler.setHasFixedSize(true);
        binding.recycler.addItemDecoration(new SpaceItemDecoration(1, 16));
        binding.recycler.post(() -> binding.recycler.scrollToPosition(adapter.getSelect()));
    }

    @Override
    public void onItemClick(Doh item) {
        callback.setDoh(item);
        dialog.dismiss();
    }
}
