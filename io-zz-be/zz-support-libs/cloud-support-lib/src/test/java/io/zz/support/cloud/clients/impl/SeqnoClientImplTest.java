package io.zz.support.cloud.clients.impl;

import io.zz.support.cloud.config.CloudProperties;
import io.zz.support.common.cloud.SeqnoClient;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeqnoClientImplTest {

    /**
     * 模拟服务端批量发号：每个 sceneCode + params 独立递增，batches 记录远程调用次数。
     */
    private static SeqnoClient.BatchSupplier supplier(AtomicInteger batches,
                                                      Map<String, AtomicInteger> sequences) {
        return (sceneCode, count, params) -> {
            batches.incrementAndGet();
            AtomicInteger seq = sequences.computeIfAbsent(sceneCode + "|" + params,
                    ignored -> new AtomicInteger());
            List<String> codes = IntStream.range(0, count)
                    .mapToObj(i -> sceneCode + "-" + seq.incrementAndGet())
                    .toList();
            return SeqnoClient.GenerateResp.builder().codes(codes).build();
        };
    }

    @Test
    void 默认每批20个_取号只读本地缓存() {
        AtomicInteger batches = new AtomicInteger();
        Map<String, AtomicInteger> sequences = new ConcurrentHashMap<>();
        SeqnoClient.BatchSupplier remote = supplier(batches, sequences);
        SeqnoClient client = SeqnoClientImpl.builder()
                .supplier((sceneCode, count, params) -> {
                    assertEquals(20, count);
                    return remote.generate(sceneCode, count, params);
                })
                .build();

        List<String> codes = IntStream.range(0, 45).mapToObj(i -> client.next("ORDER")).toList();

        assertEquals(45, codes.size());
        assertEquals(45, new HashSet<>(codes).size(), "编码不能重复");
        assertEquals("ORDER-1", codes.getFirst());
        assertEquals("ORDER-45", codes.getLast());
        // 20 + 20 + 20：未注入线程池时只在缓存耗尽才批量补充
        assertEquals(3, batches.get());
    }

    @Test
    void 场景与模板变量各自独立缓存() {
        AtomicInteger batches = new AtomicInteger();
        SeqnoClient client = SeqnoClientImpl.builder()
                .supplier(supplier(batches, new ConcurrentHashMap<>()))
                .build();

        assertEquals("ORDER-1", client.next("ORDER"));
        assertEquals("ORDER-2", client.next("ORDER"));
        assertEquals("ORDER-1", client.next("ORDER", Map.of("channel", "web")));
        assertEquals("INVOICE-1", client.next("INVOICE"));
        assertEquals(3, batches.get());

        assertEquals(List.of("ORDER-3", "ORDER-4", "ORDER-5"), client.next("ORDER", 3));
        assertEquals(3, batches.get(), "批量取号仍读本地缓存");
    }

    @Test
    void 端点配置可覆盖批量大小() {
        AtomicInteger countSeen = new AtomicInteger();
        SeqnoClient client = SeqnoClientImpl.builder()
                .endpoint(CloudProperties.Endpoint.builder()
                        .config(Map.of("batchSize", 5))
                        .build())
                .supplier((sceneCode, count, params) -> {
                    countSeen.set(count);
                    return SeqnoClient.GenerateResp.builder()
                            .codes(IntStream.range(0, count)
                                    .mapToObj(i -> sceneCode + "-" + (i + 1)).toList())
                            .build();
                })
                .build();

        assertEquals("ORDER-1", client.next("ORDER"));
        assertEquals(5, countSeen.get());
    }

    @Test
    void 低水位后台补充后_取号不再远程发号() throws Exception {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "seqno-client-test");
            thread.setDaemon(true);
            return thread;
        });
        AtomicInteger batches = new AtomicInteger();
        SeqnoClient.BatchSupplier remote = supplier(batches, new ConcurrentHashMap<>());
        CountDownLatch prefetched = new CountDownLatch(1);
        SeqnoClient client = SeqnoClientImpl.builder()
                .executor(executor)
                .supplier((sceneCode, count, params) -> {
                    if (batches.get() >= 1) {
                        prefetched.countDown();
                    }
                    return remote.generate(sceneCode, count, params);
                })
                .build();
        try {
            for (int i = 0; i < 15; i++) {
                assertEquals("ORDER-" + (i + 1), client.next("ORDER"));
            }
            // 单线程池 FIFO：栅栏任务排在后台补充之后，等它完成即补充已写入本地队列
            executor.submit(() -> {
            }).get(3, TimeUnit.SECONDS);
            assertTrue(prefetched.await(3, TimeUnit.SECONDS), "低水位应触发后台补充");
            assertEquals(2, batches.get());

            for (int i = 15; i < 20; i++) {
                assertEquals("ORDER-" + (i + 1), client.next("ORDER"));
            }
            assertEquals(2, batches.get(), "补充后继续从本地缓存读取");
        } finally {
            executor.shutdownNow();
        }
    }
}
