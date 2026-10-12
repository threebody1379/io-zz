package io.zz.infra.job.api;

import io.zz.support.common.cloud.JobLogClient;
import io.zz.support.common.cloud.vo.JobLogVO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;

/**
 * 任务日志对外契约（server-infra /job-log），供其它服务注入调用。
 * <p>
 * 使用场景：各服务在定时任务/异步任务执行前后（AOP、拦截器或业务代码里）把执行结果组装成 {@link JobLogVO}，
 * 通过 {@link #sendBatch(SendBatchReq)} 批量上报给 server-infra 落库；管理端查询走 server 自身
 * {@code /job-log/page} 等接口，不在本契约暴露。
 * <p>
 * 方法签名与 server 端 {@code JobLogController} 保持一致，双方仅通过 HTTP JSON 互通。
 */
@HttpExchange("lb://infra-server/job-log")
public interface JobLogApi {

    /**
     * 批量上报任务日志（只追加不改；失败不影响主流程，server 侧不返回明细）
     */
    @PostExchange("/save-batch")
    void sendBatch(@RequestBody SendBatchReq req);

    @PostExchange("/get-previous-context")
    JobLogClient.GetPreviousContextResp getPreviousContext(@RequestBody GetPreviousContextReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendBatchReq {
        /**
         * 日志列表（建议单批不超过 500 条）
         */
        private List<JobLogVO> logs;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GetPreviousContextReq {
        String handler;
    }
}
