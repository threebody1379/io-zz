package io.zz.mdm.supplier.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 供应商主数据（租户内统一身份）。租户隔离，status 启停，不物理删除。
 * <p>
 * code 租户内唯一且创建后不可变；tax_no 租户内非空唯一（空串规范化为 NULL 后落库）。
 * version 为聚合乐观锁，主表与联系人 / 银行账户 / 附件变更都会推进。
 * feature 位首期无登记位；不与 ECS tms_supplier 物流承运商档案打通。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_supplier", autoResultMap = true)
public class Supplier extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_SUPPLIER";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 供应商编码：租户内唯一，创建后不可变（未传时由 infra 发号器按场景 {@link #SEQNO_SCENE} 生成） */
    private String code;

    /** 供应商全称 */
    private String name;

    /** 供应商简称 */
    private String shortName;

    /** 供应商类型，未指定默认 OTHER；由 web-options 下发 */
    private SupplierType supplierType;

    /** 供应商分类 md_category.id（type = SUPPLIER）；NULL 表示未分类 */
    private Long categoryId;

    /** 统一社会信用代码/税号：租户内非空唯一；加密存储，确定性密文仍支持等值唯一约束 */
    @EncryptField(maskType = MaskType.TAXPAYER_NO)
    private String taxNo;

    /** 经营/联系地址（纯文本，不关联 md_region） */
    private String address;

    /** 备注 */
    private String remark;

    private EnableEnum status;

    /** 聚合乐观锁版本号：更新（含仅改子表）必须回传列表/详情拿到的值 */
    private Integer version;

    /** 供应商类型：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum SupplierType {
        GOODS("物料供应商"),
        SERVICE("服务供应商"),
        LOGISTICS("物流承运商"),
        OTHER("其他"),
        ;

        private final String desc;
    }
}
