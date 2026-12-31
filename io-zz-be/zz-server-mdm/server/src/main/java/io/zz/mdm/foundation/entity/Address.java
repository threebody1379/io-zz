package io.zz.mdm.foundation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * MDM 通用地址：从属主档的子表，无 tenant_id，靠 ref_type + ref_id 隔离，随主表 upsert 全量维护。
 * 字段参照 ECS MemberAddress（联系人 / 联系电话 / 省市区编码 / 详细地址），当前为 SUPPLIER / CUSTOMER 使用；
 * feature 位 DEFAULT 标记默认地址，每主档最多一条（服务层保证）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_address", autoResultMap = true)
public class Address extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属对象类型：SUPPLIER / CUSTOMER */
    private RefType refType;

    /** 归属对象ID（supplier_id / customer_id） */
    private Long refId;

    /** 联系人 */
    private String contactName;

    /** 联系电话（加密存储，仅支持 = / IN 等值检索，不纳入 keyword） */
    @EncryptField(maskType = MaskType.MOBILE)
    private String contactPhone;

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

    /** 显示顺序（升序） */
    private Integer priority;

    /** 派生读：是否默认地址（feature 位表达，不建独立列） */
    public Boolean getIsDefault() {
        return Feature.DEFAULT.isEnabled(getFeature());
    }

    public void setIsDefault(Boolean isDefault) {
        setFeature(BitMask.toggle(getFeature(), Feature.DEFAULT, Boolean.TRUE.equals(isDefault)));
    }

    /** 特性位：0/1 语义统一走基类 feature，不堆 boolean 字段。 */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        DEFAULT(1L << 0, "默认地址"),
        ;

        private final long mask;
        private final String desc;
    }
}
