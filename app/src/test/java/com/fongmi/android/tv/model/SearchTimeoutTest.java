package com.fongmi.android.tv.model;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import androidx.collection.ArrayMap;
import android.text.TextUtils;

import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.github.catvod.net.OkHttp;

import org.junit.Test;
import org.mockito.MockedStatic;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

public class SearchTimeoutTest {
    // 验证搜索及补图请求都能从无响应服务及时退出。
    @Test public void searchAndDetailRequestsHaveCallDeadlines() throws Exception {
        // 检查指定搜索阶段的真实网络等待上限。
        verifyTimeout(false);
        // 检查指定搜索阶段的真实网络等待上限。
        verifyTimeout(true);
    }

    // 检查指定搜索阶段的真实网络等待上限。
    private void verifyTimeout(boolean detail) throws Exception {
        ExecutorService server = Executors.newSingleThreadExecutor();
        CountDownLatch release = new CountDownLatch(1);
        try (ServerSocket socket = new ServerSocket(0); MockedStatic<OkHttp> network = mockStatic(OkHttp.class); MockedStatic<TextUtils> text = mockStatic(TextUtils.class)) {
            text.when(() -> TextUtils.join(anyString(), any(Iterable.class))).thenReturn("id");
            server.submit(() -> {
                try (Socket accepted = socket.accept()) {
                    release.await(3, TimeUnit.SECONDS);
                }
                return null;
            });
            String endpoint = "http://127.0.0.1:" + socket.getLocalPort() + "/";
            OkHttpClient real = new OkHttpClient();
            network.when(() -> OkHttp.newCall(anyString(), anyMap(), any(ArrayMap.class)))
                    .thenAnswer(call -> real.newCall(new Request.Builder().url(endpoint).build()));
            network.when(() -> OkHttp.newCall(anyString(), anyMap(), nullable(RequestBody.class)))
                    .thenAnswer(call -> real.newCall(new Request.Builder().url(endpoint).build()));
            Site site = mock(Site.class);
            when(site.getApi()).thenReturn(endpoint);
            when(site.getExt()).thenReturn("");
            when(site.getHeader()).thenReturn(Map.of());
            when(site.getType()).thenReturn(1);
            when(site.getCategories()).thenReturn(List.of());
            Result result = mock(Result.class);
            Vod vod = mock(Vod.class);
            when(vod.getPic()).thenReturn("");
            when(vod.getId()).thenReturn("id");
            when(result.getVod()).thenReturn(vod);
            when(result.getList()).thenReturn(List.of(vod));
            SiteViewModel model = new SiteViewModel();
            long start = System.nanoTime();
            try {
                if (detail) {
                    // 为搜索补图请求设置有限等待时间。
                    model.fetchSearchPic(site, result, 300);
                } else {
                    // 为搜索接口请求设置有限等待时间。
                    model.callSearch(site, new ArrayMap<>(), 300);
                }
                fail("Request should time out");
            } catch (java.io.InterruptedIOException expected) {
                long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                assertTrue("deadline took " + elapsed + "ms", elapsed < 2000);
            }
        } finally {
            release.countDown();
            server.shutdownNow();
        }
    }
}
