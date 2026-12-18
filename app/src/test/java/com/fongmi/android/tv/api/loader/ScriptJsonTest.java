package com.fongmi.android.tv.api.loader;

import static org.junit.Assert.*;

import com.fongmi.quickjs.bean.Req;
import com.fongmi.quickjs.bean.Res;
import com.google.gson.JsonSyntaxException;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class ScriptJsonTest {
    // 并发解析脚本请求和响应不串数据。
    @Test public void parsesConcurrentRequestsAndResponses() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> tasks = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                int value = i;
                tasks.add(pool.submit(() -> {
                    // 复用解析器读取脚本请求参数。
                    Req request = Req.objectFrom("{\"timeout\":" + (1000 + value) + ",\"body\":\"request" + value + "\"}");
                    // 复用解析器读取脚本响应内容。
                    Res response = Res.objectFrom("{\"code\":" + (200 + value) + ",\"buffer\":2}");
                    assertEquals(Integer.valueOf(1000 + value), request.getTimeout());
                    assertEquals("request" + value, request.getBody());
                    assertEquals(200 + value, response.getCode());
                    assertEquals(2, response.getBuffer());
                }));
            }
            for (Future<?> task : tasks) task.get();
            // 复用解析器读取脚本请求参数。
            assertThrows(JsonSyntaxException.class, () -> Req.objectFrom("{"));
            // 复用解析器读取脚本响应内容。
            assertNull(Res.objectFrom("null"));
        } finally {
            pool.shutdownNow();
        }
    }
}
