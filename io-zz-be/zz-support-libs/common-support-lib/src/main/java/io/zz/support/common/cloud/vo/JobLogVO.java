package io.zz.support.common.cloud.vo;

import lombok.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 任务日志上报模型：各服务把一次任务执行的状态与上下文组装成本对象，
 * 通过 {@code JobLogApi#sendBatch} 批量上报给 infra 落库。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobLogVO {
    /**
     * 链路 traceId
     */
    private String traceId;

    /**
     * 任务名称
     */
    private String name;

    /**
     * 处理类 / handler 标识
     */
    private String handler;

    /**
     * 任务状态：取值见 {@link Status}（SUCCESS / FAIL）
     */
    private Status status;

    /**
     * 任务上下文（Map，落库为 JSON 列）
     */
    private Map<String, Object> context;

    /**
     * 任务结果（Map，落库为 JSON 列）
     */
    private Map<String, Object> result;

    /**
     * 任务开始时间
     */
    private LocalDateTime startTime;

    /**
     * 任务结束时间
     */
    private LocalDateTime endTime;

    /**
     * 失败原因（status = FAIL 时填写）
     */
    private String errorMsg;

    @Getter
    @AllArgsConstructor
    public enum Status {
        SUCCESS("成功"),
        FAIL("失败");
        private final String desc;
    }
}
