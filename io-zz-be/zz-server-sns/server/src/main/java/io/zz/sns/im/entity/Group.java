package io.zz.sns.im.entity;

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

/** 内部 IM 群主档；status 控制可用性，muted 控制全员禁言，version 用于并发成员变更 CAS。 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_group", autoResultMap = true)
public class Group extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 群名称 */
    private String name;
    /** 群主账号（IAM account_id），群主不受禁言限制且不可被移除 */
    private Long ownerId;
    /** 群公告 */
    private String notice;
    /** 群状态：禁用后不允许继续入群 */
    private Status status;
    /** 全员禁言：开启后仅群主可发言 */
    private Boolean muted;
    /** 聚合乐观锁：入群 / 成员变更 CAS 防并发覆盖 */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum Status {
        ENABLE("启用"),
        DISABLE("禁用"),
        ;
        /** 展示文案 */
        private final String desc;
    }
}
