package com.fongmi.android.tv.ui.dialog;

import android.view.LayoutInflater;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.Setting;
import com.fongmi.android.tv.databinding.TvDialogSpeedBinding;
import com.fongmi.android.tv.impl.SpeedCallback;
import com.fongmi.android.tv.utils.KeyUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class TvSpeedDialog {

    private final TvDialogSpeedBinding binding;
    private final SpeedCallback callback;
    private final AlertDialog dialog;

    // 创建电视端弹窗。
    public static TvSpeedDialog create(FragmentActivity activity) {
        // 创建电视端弹窗。
        return new TvSpeedDialog(activity);
    }

    // 创建电视端弹窗。
    public TvSpeedDialog(FragmentActivity activity) {
        this.callback = (SpeedCallback) activity;
        this.binding = TvDialogSpeedBinding.inflate(LayoutInflater.from(activity));
        this.dialog = new MaterialAlertDialogBuilder(activity).setView(binding.getRoot()).create();
    }

    public void show() {
        initDialog();
        initView();
        initEvent();
    }

    private void initDialog() {
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        dialog.show();
    }

    private void initView() {
        binding.slider.setValue(Setting.getSpeed());
    }

    private void initEvent() {
        binding.slider.addOnChangeListener((slider, value, fromUser) -> callback.setSpeed(value));
        binding.slider.setOnKeyListener((view, keyCode, event) -> {
            boolean enter = KeyUtil.isEnterKey(event);
            if (enter) dialog.dismiss();
            return enter;
        });
    }
}
