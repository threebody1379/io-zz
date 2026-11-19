package io.zz.mdm.customer.domain;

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
 * 客户主数据（租户内统一身份）。租户隔离，status 启停，不物理删除。
 * <p>
 * code 租户内唯一且创建后不可变；tax_no 租户内可空唯一（空串由服务层规范化为 NULL 后落库），加密存储。
 * version 为聚合乐观锁，主表与通用从表（联系人 / 银行账户 / 地址 / 附件）变更都会推进。
 * 联系人 / 银行账户 / 地址 / 附件 / 分类 / 日志复用 foundation 通用表，靠 ref_type / type = CUSTOMER 区分。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_customer", autoResultMap = true)
public class Customer extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_CUSTOMER";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 客户编码：租户内唯一，创建后不可变（未传时由 infra 发号器按场景 {@link #SEQNO_SCENE} 生成） */
    private String code;

    /** 客户全称 */
    private String name;

    /** 客户简称 */
    private String shortName;

    /** 客户类型，未指定默认 ENTERPRISE；由 web-options 下发 */
    private CustomerType customerType;

    /** 客户分类 md_category.id（type = CUSTOMER）；NULL 表示未分类 */
    private Long categoryId;

    /** 统一社会信用代码/税号：租户内可空唯一；加密存储，确定性密文仍支持等值唯一约束 */
    @EncryptField(maskType = MaskType.TAXPAYER_NO)
    private String taxNo;

    /** 经营/联系地址（纯文本，不关联 md_region） */
    private String address;

    /** 备注 */
    private String remark;

    private EnableEnum status;

    /** 聚合乐观锁版本号：更新（含仅改子表）必须回传列表/详情拿到的值 */
    private Integer version;

    /** 客户类型：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum CustomerType {
        ENTERPRISE("企业客户"),
        INDIVIDUAL("个人客户"),
        GOVERNMENT("政府机构"),
        OTHER("其他"),
        ;

        private final String desc;
    }
}
