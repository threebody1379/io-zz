package io.zz.support.common.cloud;

import io.zz.support.common.cloud.vo.JobLogVO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 用于向infra服务上报任务执行状态
 */
public interface JobLogClient {

    /**
     * 暂存一条任务日志，不阻塞业务线程；达到批量阈值或周期到达时批量上报。
     */
    void report(JobLogVO jobLog);

    GetPreviousContextResp getPreviousContext(String handler);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GetPreviousContextResp {
        public static final GetPreviousContextResp EMPTY = GetPreviousContextResp.builder()
                .context(Map.of())
                .build();

        Map<String, Object> context;
    }



    interface JobLogFunction {
        void consume(List<JobLogVO> logs);

        GetPreviousContextResp getPreviousContext(String handler);
    }
}
