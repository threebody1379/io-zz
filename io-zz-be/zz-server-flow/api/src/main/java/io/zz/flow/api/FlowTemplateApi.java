package io.zz.flow.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

/**
 * 流程模板对外契约：供 ticket 等服务按租户内唯一编码解析模板ID。
 * <p>
 * 只返回发起流程所需的最小字段；模板不存在 / 未启用时由 flow-server 抛异常。
 */
@HttpExchange("lb://flow-server/template")
public interface FlowTemplateApi {

    /** 按流程编码查询已启用的模板 */
    @PostExchange("/by-code")
    TemplateDTO getByCode(@RequestBody ByCodeReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ByCodeReq {
        private String code;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TemplateDTO {
        private Long id;
        private String code;
        private String name;
        private String status;
        private String flowableDefId;
        private Integer version;
    }
}
