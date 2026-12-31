package io.zz.infra.job.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.cloud.vo.JobLogVO.Status;
import io.zz.support.dao.entity.InsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 任务日志：各服务通过 {@code JobLogApi#sendBatch} 批量上报的定时任务/异步任务执行记录。
 * <p>
 * 只增不改（无业务修改入口），因此继承 {@link InsertEntity} 而非 UpsertEntity，不落 modifier 等列；
 * 任务为全局共享数据，无租户隔离，故不使用 InsertTenantEntity（表也无 tenant_id 列）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "job_log", autoResultMap = true)
public class JobLog extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 来源服务名（如 iam / infra）
     */
    private String serverName;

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
     * 任务状态：取值见 {@link JobLogVO.Status}（SUCCESS / FAIL）
     */
    private Status status;

    /**
     * 任务上下文（JSON 列；任务可把上次执行的上下文透传给下一次执行）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> context;

    /**
     * 任务结果（JSON 列）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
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
     * 失败原因
     */
    private String errorMsg;
}
