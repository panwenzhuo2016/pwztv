package com.fongmi.android.tv.ui.dialog;

import android.content.DialogInterface;
import android.view.View;
import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Util;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class WebDialog {

    private final AlertDialog dialog;

    public static WebDialog create(View view) {
        return new WebDialog(view);
    }

    public WebDialog(View view) {
        this.dialog = new MaterialAlertDialogBuilder(App.activity()).setView(view).create();
        this.dialog.setOnDismissListener((DialogInterface.OnDismissListener) view);
    }

    public WebDialog show() {
        // 按设备类型设置网页弹窗尺寸。
        initDialog();
        return this;
    }

    public void dismiss() {
        dialog.setOnDismissListener(null);
        dialog.dismiss();
    }

    // 按设备类型设置网页弹窗尺寸。
    private void initDialog() {
        // 判断当前页面是否使用电视模式。
        if (Util.isLeanback()) {
            WindowManager.LayoutParams params = dialog.getWindow().getAttributes();
            params.height = (int) (ResUtil.getScreenHeight() * 0.8f);
            params.width = (int) (ResUtil.getScreenWidth() * 0.8f);
            dialog.getWindow().setAttributes(params);
        }
        dialog.getWindow().setDimAmount(0);
        dialog.show();
    }
}
