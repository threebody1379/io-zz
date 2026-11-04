package io.zz.infra.xxx.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 主档 / 主单据实体：需要租户隔离，表必须有 tenant_id 列。
 * 从属子表、关联表、append-only 日志流水表不建 tenant_id 列，继承 UpsertEntity（纯追加表可用 InsertEntity），
 * 可见性由已隔离的父表通过 xxxId 间接决定；全局共享数据同样用非租户基类。
 * 需隔离且纯追加的表用 InsertTenantEntity，表与写入代码都不带 modifier* 字段。
 * 子表实体另外必须：
 * 1. 用 @SuperBuilder(toBuilder = true)（upsert 里要用 toBuilder 填充操作人）；
 * 2. 加外键字段 private Long xxxId;（ServiceImpl 的 assemble 用 XxxItem::getXxxId 分组）；
 * 3. @TableName 用子表名 xxx_item。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "xxx", autoResultMap = true)
public class Xxx extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String sValue;

    private Long orgId;

    private String orgName;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        TEST(1L << 0, "测试"),
        ;

        private final long mask;
        private final String desc;
    }
}
