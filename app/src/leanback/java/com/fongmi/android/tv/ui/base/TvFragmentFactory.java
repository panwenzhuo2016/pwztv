package com.fongmi.android.tv.ui.base;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentFactory;

import com.fongmi.android.tv.ui.dialog.TvPassDialog;
import com.fongmi.android.tv.ui.fragment.TvCollectFragment;
import com.fongmi.android.tv.ui.fragment.TvFolderFragment;
import com.fongmi.android.tv.ui.fragment.TvTypeFragment;

public final class TvFragmentFactory extends FragmentFactory {

    // 将旧电视页面类名映射到当前类名。
    static String resolve(String className) {
        return switch (className) {
            case "com.fongmi.android.tv.ui.fragment.CollectFragment" -> TvCollectFragment.class.getName();
            case "com.fongmi.android.tv.ui.fragment.FolderFragment" -> TvFolderFragment.class.getName();
            case "com.fongmi.android.tv.ui.fragment.TypeFragment" -> TvTypeFragment.class.getName();
            case "com.fongmi.android.tv.ui.dialog.PassDialog" -> TvPassDialog.class.getName();
            default -> className;
        };
    }

    // 按兼容类名恢复电视页面。
    @NonNull
    @Override
    public Fragment instantiate(@NonNull ClassLoader classLoader, @NonNull String className) {
        // 将旧电视页面类名映射到当前类名。
        return super.instantiate(classLoader, resolve(className));
    }
}
