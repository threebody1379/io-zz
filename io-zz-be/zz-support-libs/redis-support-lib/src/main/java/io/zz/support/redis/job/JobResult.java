package io.zz.support.redis.job;


import io.zz.support.common.cloud.vo.JobLogVO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 任务执行结果。
 * <p>
 * 被 {@link JobWatcher} 标注的任务方法可以返回本对象，AOP 会把它转成上报的 {@code job_log}：
 * {@link #status} 写入 job_log.status，{@link #results} 写入 job_log.result，{@link #context} 写入
 * job_log.context（下一次执行时可通过 {@link JobContext} 参数取回）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobResult {

    /**
     * 任务状态，为空时按 {@link JobLogVO.Status#SUCCESS} 处理
     */
    private JobLogVO.Status status;

    /**
     * 任务业务结果，序列化后写入 job_log.result；为空时不写入
     */
    private Map<String, Object> results;

    /**
     * 上下文
     */
    private Map<String, Object> context;
}
