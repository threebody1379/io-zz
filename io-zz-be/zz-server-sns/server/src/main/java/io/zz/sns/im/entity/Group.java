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

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_group", autoResultMap = true)
public class Group extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;
    private Long ownerId;
    private String notice;
    private Status status;
    /** 聚合乐观锁：入群 CAS 防超员 */
    private Integer version;

    @Getter
    @AllArgsConstructor
    public enum Status {
        ENABLE("启用"),
        DISABLE("禁用"),
        ;
        private final String desc;
    }
}
