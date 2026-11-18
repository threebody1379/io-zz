package io.zz.mdm.supplier.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 供应商联系人：从属供应商，无 tenant_id，靠 supplier_id 间接隔离，随主表 upsert 全量维护。
 * feature 位 PRIMARY 标记主联系人，每供应商最多一条（服务层保证）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_supplier_contact", autoResultMap = true)
public class SupplierContact extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long supplierId;

    /** 联系人姓名 */
    private String name;

    /** 所属部门 */
    private String department;

    /** 联系电话（加密存储，仅支持 = / IN 等值检索，不纳入 keyword） */
    @EncryptField(maskType = MaskType.MOBILE)
    private String phone;

    /** 联系邮箱（加密存储，仅支持 = / IN 等值检索，不纳入 keyword） */
    @EncryptField(maskType = MaskType.EMAIL)
    private String email;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 派生读：是否主联系人（feature 位表达，不建独立列） */
    public Boolean getIsPrimary() {
        return Feature.PRIMARY.isEnabled(getFeature());
    }

    public void setIsPrimary(Boolean isPrimary) {
        setFeature(BitMask.toggle(getFeature(), Feature.PRIMARY, Boolean.TRUE.equals(isPrimary)));
    }

    /** 特性位：0/1 语义统一走基类 feature，不堆 boolean 字段。 */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        PRIMARY(1L << 0, "主联系人"),
        ;

        private final long mask;
        private final String desc;
    }
}
