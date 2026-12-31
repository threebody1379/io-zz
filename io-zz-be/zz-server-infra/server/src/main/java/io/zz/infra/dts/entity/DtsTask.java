package io.zz.infra.dts.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 上传下载中心任务：记录用户导入 / 导出任务的全生命周期。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "dts_task", autoResultMap = true)
public class DtsTask extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 来源服务名（如 iam / infra）
     */
    private String servername;

    /**
     * 业务场景（如 account_import）
     */
    private String scene;

    /**
     * 任务类型：导入 / 导出
     */
    private Type type;

    /**
     * 任务状态
     */
    private Status status;

    /**
     * 文件名
     */
    private String filename;

    /**
     * 文件下载地址
     */
    private String url;

    /**
     * 失败原因
     */
    private String failMsg;

    /**
     * 数据行数
     */
    private Integer rowCount;

    /**
     * 结束时间
     */
    private LocalDateTime endTime;

    @Getter
    @AllArgsConstructor
    public enum Type {
        IMPORT("导入"),
        EXPORT("导出");

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("待处理"),
        PROCESSING("处理中"),
        SUCCESS("成功"),
        FAIL("失败");

        private final String desc;
    }
}
