package io.zz.flow.instance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 流程实例（申请单）
 * <p>
 * 发起流程时启动 Flowable 流程实例并落库业务上下文：标题、表单数据快照、发起人、状态。
 * 流程流转状态以 Flowable 引擎为准，本表 status 由服务端在发起 / 审批 / 撤销时同步维护；
 * 模板信息（编码/名称/表单）按快照冗余存储，模板后续改名不影响历史申请单展示。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_instance", autoResultMap = true)
public class Instance extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 申请单号（租户内唯一，系统生成）
     */
    private String code;

    /**
     * 申请标题
     */
    private String title;

    /**
     * 流程模板ID
     */
    private Long templateId;

    /**
     * 流程编码（模板快照）
     */
    private String templateCode;

    /**
     * 流程名称（模板快照）
     */
    private String templateName;

    /**
     * 发起时使用的表单ID
     */
    private Long formId;

    /**
     * Flowable 流程实例ID
     */
    private String flowableProcessInstanceId;

    /**
     * Flowable 流程定义ID
     */
    private String flowableDefId;

    /**
     * 表单数据快照（发起时提交的值，同步作为流程变量供条件表达式使用）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> formData;

    /**
     * 发起人ID
     */
    private Long applicantPersonId;

    /**
     * 发起人姓名
     */
    private String applicantPersonName;

    /**
     * 发起人机构ID
     */
    private Long orgId;

    /**
     * 发起人机构名称
     */
    private String orgName;

    /**
     * 状态：RUNNING 审批中 / APPROVED 已通过 / REJECTED 已驳回 / CANCELLED 已撤销
     */
    private Status status;

    @Getter
    @AllArgsConstructor
    public enum Status {
        RUNNING("审批中"),
        APPROVED("已通过"),
        REJECTED("已驳回"),
        CANCELLED("已撤销"),
        ;

        /**
         * 中文描述：web-options 直接取此值，与前端字典保持一致
         */
        private final String desc;
    }

    /**
     * 发起时间
     */
    private LocalDateTime startTime;

    /**
     * 结束时间（通过 / 驳回 / 撤销时回填）
     */
    private LocalDateTime endTime;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }
}
