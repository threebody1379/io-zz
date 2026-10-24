package io.zz.ecs.member.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 会员收货地址。每个会员可维护多个地址，默认地址唯一（设置默认时自动清掉该会员其它地址的默认位）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_address", autoResultMap = true)
public class MemberAddress extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会员ID */
    private Long memberId;

    /** 收货人 */
    private String receiverName;

    /** 收货电话（加密存储） */
    @EncryptField
    private String receiverPhone;

    /** 省 */
    private String province;

    /** 省编码（region.code，来自 /region） */
    private String provinceCode;

    /** 市 */
    private String city;

    /** 市编码（region.code，来自 /region） */
    private String cityCode;

    /** 区/县 */
    private String district;

    /** 区/县编码（region.code，来自 /region） */
    private String districtCode;

    /** 镇/乡/街道（选填） */
    private String town;

    /** 镇编码（region.code，来自 /region，选填） */
    private String townCode;

    /** 详细地址 */
    private String detail;

    /** 状态 */
    private EnableEnum status;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        DEFAULT(1L << 0, "默认地址"),
        ;

        private final long mask;
        private final String desc;
    }
}
