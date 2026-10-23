package io.zz.ecs.member.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 会员发票抬头。每个会员可维护多个抬头，默认抬头唯一（设置默认时自动清掉该会员其它抬头的默认位）。
 * 个人抬头填名称即可；单位抬头必须填纳税人识别号。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_invoice_title", autoResultMap = true)
public class MemberInvoiceTitle extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会员ID */
    private Long memberId;

    /** 抬头类型：PERSONAL-个人 / COMPANY-单位 */
    private Type type;

    /** 抬头名称（个人姓名或单位名称） */
    private String title;

    /** 纳税人识别号（单位必填） */
    private String taxNo;

    /** 状态 */
    private EnableEnum status;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        DEFAULT(1L << 0, "默认抬头"),
        ;

        private final long mask;
        private final String desc;
    }

    /** 发票抬头类型。 */
    @Getter
    @AllArgsConstructor
    public enum Type {
        PERSONAL("个人"),
        COMPANY("单位"),
        ;
        private final String desc;
    }
}
