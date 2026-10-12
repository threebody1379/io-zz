package io.zz.infra.oplog.api;

import io.zz.support.common.cloud.vo.OplogVO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;

/**
 * 操作日志对外契约（server-infra /oplog），供其它服务注入调用。
 * <p>
 * 使用场景：各服务在接口入口统一拦截（拦截器/AOP/过滤器），把调用元数据组装成 {@link OpLog}，
 * 通过 {@link #sendBatch(SendBatchReq)} 批量上报给 server-infra 落库；管理端查询走 server 自身
 * {@code /oplog/page} 等接口，不在本契约暴露。
 * <p>
 * 方法签名与 server 端 {@code OplogController} 保持一致，双方仅通过 HTTP JSON 互通。
 */
@HttpExchange("lb://infra-server/oplog")
public interface OplogApi {

    /**
     * 批量上报操作日志（只追加不改；失败不影响主流程，server 侧不返回明细）
     */
    @PostExchange("/save-batch")
    void sendBatch(@RequestBody SendBatchReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendBatchReq {
        /**
         * 日志列表（建议单批不超过 500 条）
         */
        private List<OplogVO> logs;
    }
}
