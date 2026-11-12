package io.zz.support.common.cloud;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 发号器客户端契约：一次向 infra-server 批量取一段编码缓存在本地，业务取号时直接读本地缓存。
 * <p>
 * 与 {@link ConfigClient} 一样作为独立契约放在 common-support-lib，避免业务服务强依赖 infra-api。
 * 默认每批取 20 个（见 {@code SeqnoClientImpl}），缓存低于水位时后台补充，耗尽时才同步等待一次补充。
 * <p>
 * 注意：批量取号会消耗服务端流水，客户端缓存因进程重启丢失时表现为「跳号」而非重复号；
 * 取号失败必须显式报错，不能返回伪造编码。
 */
public interface SeqnoClient {

    /**
     * 从本地缓存取下一个编码；缓存为空时由实现同步补一批。
     */
    default String next(String sceneCode) {
        return next(sceneCode, Map.of());
    }

    /**
     * 带模板变量取号（供 ${param:key} 渲染）；params 不同的编码各自独立缓存，避免串号。
     */
    String next(String sceneCode, Map<String, Object> params);

    /**
     * 一次取 count 个连续编码，仍走本地缓存。
     */
    default List<String> next(String sceneCode, int count) {
        if (count <= 0) {
            return List.of();
        }
        List<String> codes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            codes.add(next(sceneCode));
        }
        return codes;
    }

    /**
     * 批量发号响应，字段与 {@code io.zz.infra.seqno.SeqnoApi.GenerateResp} 对齐。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GenerateResp {
        String sceneCode;
        Long seqValue;
        String bizDate;
        List<String> codes;
    }

    /**
     * 底层传输：cloud-support-lib 注入 RestClient（infra 内部也可直连 Service）。
     */
    @FunctionalInterface
    interface BatchSupplier {
        GenerateResp generate(String sceneCode, int count, Map<String, Object> params);
    }
}
