package io.zz.infra.xxx.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 主表实体。
 * 子表实体同样继承 UpsertEntity，且必须：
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
public class Xxx extends UpsertEntity {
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
