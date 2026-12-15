package com.fongmi.android.tv.bean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import android.text.TextUtils;

import com.github.catvod.utils.Trans;

import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Locale;

public class FlagTest {
    // 反查分隔符、缺省集名及同名首条地址。
    @Test public void retainsFirstUrlAndNumbering() {
        try (MockedStatic<TextUtils> text = mockStatic(TextUtils.class);
             MockedStatic<Trans> trans = mockStatic(Trans.class)) {
            text.when(() -> TextUtils.isEmpty(any())).thenAnswer(call -> {
                CharSequence value = call.getArgument(0);
                return value == null || value.length() == 0;
            });
            trans.when(Trans::pass).thenReturn(true);
            Flag flag = new Flag();
            // 按集名去重并保留首条地址。
            flag.setEpisodes(" A $first$token#A$other#$three#four#");
            // 按集名去重并保留首条地址。
            flag.setEpisodes("A$again#B$");
            List<Episode> items = flag.getEpisodes();
            assertEquals(4, items.size());
            assertEquals("first$token", items.get(0).getUrl());
            assertEquals(String.format(Locale.getDefault(), "%02d", 3), items.get(1).getName());
            assertEquals("three", items.get(1).getUrl());
            assertEquals("four", items.get(2).getUrl());
            assertEquals("B", items.get(3).getName());
            assertEquals("", items.get(3).getUrl());
        }
    }

    // 反查正倒序合并保留已选剧集对象。
    @Test public void mergeKeepsSelectionAndInsertionOrder() {
        try (MockedStatic<TextUtils> text = mockStatic(TextUtils.class)) {
            Episode a = new Episode(), b = new Episode(), c = new Episode(), duplicate = new Episode();
            a.setName("A");
            b.setName("B");
            c.setName("C");
            duplicate.setName("B");
            for (boolean reverse : new boolean[]{false, true}) {
                Flag flag = new Flag();
                flag.getEpisodes().add(a);
                // 批量合并新集并保持原有正倒序。
                flag.mergeEpisodes(List.of(b, a, duplicate, c), reverse);
                assertEquals(reverse ? List.of(c, b, a) : List.of(a, b, c), flag.getEpisodes());
                assertSame(b, flag.getEpisodes().get(1));
                assertSame(a, flag.getEpisodes().get(reverse ? 2 : 0));
            }
        }
    }
}
