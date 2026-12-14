package com.fongmi.android.tv.ui.dialog;

import android.view.View;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.api.source.SourceProbe;
import com.fongmi.android.tv.api.source.SourceProbeStore;
import com.fongmi.android.tv.R;

public final class SourceProbeDialog {
    private SourceProbeDialog() {}

    // 配置全源重测并在检测进度变化时刷新列表。
    public static void bind(AlertDialog dialog, View list, Runnable refresh) {
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
            // 重新检测当前配置中的点播与直播来源。
            SourceProbe.retestAll();
        });
        Runnable poll = new Runnable() {
            private int version = -1;

            // 仅在检测状态变化时重新绑定来源列表。
            @Override public void run() {
                if (!dialog.isShowing()) return;
                // 获取检测状态变化的版本号。
                int current = SourceProbeStore.version();
                if (version != current) {
                    version = current;
                    // 获取尚未完成的来源总数。
                    int remaining = SourceProbeStore.remaining();
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(remaining == 0);
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setText(remaining == 0 ? dialog.getContext().getString(R.string.source_probe_retest)
                            : dialog.getContext().getString(R.string.source_probe_progress, remaining));
                    refresh.run();
                }
                list.postDelayed(this, 1000);
            }
        };
        dialog.setOnDismissListener(ignored -> list.removeCallbacks(poll));
        list.post(poll);
    }
}
