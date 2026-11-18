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
 * 供应商银行账户：从属供应商，无 tenant_id，靠 supplier_id 间接隔离，随主表 upsert 全量维护。
 * feature 位 DEFAULT 标记默认账户，每供应商最多一条（服务层保证）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_supplier_bank", autoResultMap = true)
public class SupplierBank extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long supplierId;

    /** 开户银行 */
    private String bankName;

    /** 开户支行 */
    private String bankBranch;

    /** 账户名称 */
    private String accountName;

    /** 银行账号（加密存储，确定性密文，仅支持 = / IN 等值检索，不纳入 keyword） */
    @EncryptField(maskType = MaskType.BANK_CARD)
    private String accountNo;

    /** 账户类型，未指定默认 PUBLIC；由 web-options 下发 */
    private AccountType accountType;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 派生读：是否默认账户（feature 位表达，不建独立列） */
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
        DEFAULT(1L << 0, "默认账户"),
        ;

        private final long mask;
        private final String desc;
    }

    /** 账户类型：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum AccountType {
        PUBLIC("对公账户"),
        PRIVATE("私人账户"),
        ;

        private final String desc;
    }
}
