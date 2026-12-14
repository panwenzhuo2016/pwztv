package com.fongmi.android.tv.ui.dialog;

import android.view.Window;
import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.utils.ResUtil;

import org.junit.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class TvListDialogTest {
    // 空列表不显示弹窗或访问窗口。
    @Test public void emptyListDoesNotOpenDialog() {
        AlertDialog dialog = mock(AlertDialog.class);
        // 展示非空电视列表并设置统一宽度。
        assertFalse(TvListDialog.show(dialog, 0));
        verifyNoInteractions(dialog);
    }

    // 非空列表保留原宽度和显示顺序。
    @Test public void nonEmptyListKeepsWindowAttributesAndOrder() {
        AlertDialog dialog = mock(AlertDialog.class);
        Window window = mock(Window.class);
        WindowManager.LayoutParams params = mock(WindowManager.LayoutParams.class);
        when(dialog.getWindow()).thenReturn(window);
        when(window.getAttributes()).thenReturn(params);
        try (MockedStatic<ResUtil> resources = mockStatic(ResUtil.class)) {
            resources.when(ResUtil::getScreenWidth).thenReturn(1920);
            // 展示非空电视列表并设置统一宽度。
            assertTrue(TvListDialog.show(dialog, 3));
        }
        assertEquals(768, params.width);
        InOrder order = inOrder(window, dialog);
        order.verify(window).getAttributes();
        order.verify(window).setAttributes(params);
        order.verify(window).setDimAmount(0);
        order.verify(dialog).show();
    }
}
