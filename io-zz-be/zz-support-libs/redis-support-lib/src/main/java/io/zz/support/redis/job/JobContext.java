package io.zz.support.redis.job;


import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 任务上下文。
 * <p>
 * 被 {@link JobWatcher} 标注的任务方法可以声明一个 {@link JobContext} 参数，
 * 切面会在执行前把该任务上一次执行的 context 填入，任务执行后通过 {@link JobResult#getContext()}
 * 回写新的 context，从而实现"断点续跑"式的增量任务。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobContext {

    /**
     * 上一次执行留下的上下文；首次执行为空 Map。这里是可变 Map，任务代码可直接写入
     */
    private Map<String, Object> context;
}
