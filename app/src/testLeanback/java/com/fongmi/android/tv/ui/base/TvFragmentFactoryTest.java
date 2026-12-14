package com.fongmi.android.tv.ui.base;

import static org.junit.Assert.assertEquals;

import com.fongmi.android.tv.ui.dialog.TvPassDialog;
import com.fongmi.android.tv.ui.fragment.TvCollectFragment;
import com.fongmi.android.tv.ui.fragment.TvFolderFragment;
import com.fongmi.android.tv.ui.fragment.TvTypeFragment;

import org.junit.Test;

public class TvFragmentFactoryTest {

    // 验证旧电视页面类名映射到新类。
    @Test
    public void resolvesLegacyTelevisionClasses() {
        // 将旧电视页面类名映射到当前类名。
        assertEquals(TvCollectFragment.class.getName(), TvFragmentFactory.resolve("com.fongmi.android.tv.ui.fragment.CollectFragment"));
        // 将旧电视页面类名映射到当前类名。
        assertEquals(TvFolderFragment.class.getName(), TvFragmentFactory.resolve("com.fongmi.android.tv.ui.fragment.FolderFragment"));
        // 将旧电视页面类名映射到当前类名。
        assertEquals(TvTypeFragment.class.getName(), TvFragmentFactory.resolve("com.fongmi.android.tv.ui.fragment.TypeFragment"));
        // 将旧电视页面类名映射到当前类名。
        assertEquals(TvPassDialog.class.getName(), TvFragmentFactory.resolve("com.fongmi.android.tv.ui.dialog.PassDialog"));
    }

    // 验证其他页面类名保持不变。
    @Test
    public void leavesOtherClassesUnchanged() {
        // 将旧电视页面类名映射到当前类名。
        assertEquals("example.OtherFragment", TvFragmentFactory.resolve("example.OtherFragment"));
    }
}
