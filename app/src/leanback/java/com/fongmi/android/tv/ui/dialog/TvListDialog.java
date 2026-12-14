package com.fongmi.android.tv.ui.dialog;

import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.utils.ResUtil;

final class TvListDialog {
    // 展示非空电视列表并设置统一宽度。
    static boolean show(AlertDialog dialog, int count) {
        if (count == 0) return false;
        WindowManager.LayoutParams params = dialog.getWindow().getAttributes();
        params.width = (int) (ResUtil.getScreenWidth() * 0.4f);
        dialog.getWindow().setAttributes(params);
        dialog.getWindow().setDimAmount(0);
        dialog.show();
        return true;
    }
}
