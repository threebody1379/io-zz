package io.zz.infra.seqno;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Map;

@HttpExchange("lb://infra-server/seqno")
public interface SeqnoApi {

    /**
     * 原子批量发号：按场景规则一次性生成 count 个连续编码。
     * 调用方通常一次拉取一批并在本地缓存，避免频繁 RPC。
     * 服务间调用以 Zz-Servername 标识调用方，须在发号场景的 owner 归属服务列表中（owner 未配置时不校验）。
     */
    @PostExchange("/generate")
    GenerateResp generate(@RequestBody GenerateReq req);

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GenerateReq {
        @NotBlank(message = "场景编码不能为空")
        String sceneCode;
        /**
         * 一次性获取的编码个数（>=1），调用方据此批量拉取并在客户端缓存
         */
        @NotNull(message = "获取数量不能为空")
        @Min(value = 1, message = "获取数量必须 >= 1")
        Integer count;
        /**
         * 模板变量，供 ${param:key} 段渲染。只影响编码文本，不参与流水计数（同一场景共享一个流水）。
         */
        Map<String, Object> params;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GenerateResp {
        String sceneCode;
        /**
         * 本批第一条的流水值
         */
        Long seqValue;
        String bizDate;
        /**
         * 本批生成的编码（数量 = count），按顺序连续
         */
        List<String> codes;
    }
}
