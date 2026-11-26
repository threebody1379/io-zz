package io.zz.mdm.contract.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 合同主数据（租户内统一身份）。租户隔离，status 启停，不物理删除。
 * <p>
 * 甲方 party_a_org_id 引用 md_org.id，且组织类型必须为 COMPANY；乙方由 party_b_type 区分，
 * party_b_id 引用 md_supplier.id（SUPPLIER）或 md_customer.id（CUSTOMER）。
 * 甲乙双方在创建后不可修改；合同附件 / 变更日志复用 foundation 通用表（ref_type = CONTRACT）。
 * version 为聚合乐观锁：主表与附件变更都会推进。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_contract", autoResultMap = true)
public class Contract extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_CONTRACT";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 合同编码：租户内唯一，创建后不可变（未传时由 infra 发号器按场景 {@link #SEQNO_SCENE} 生成） */
    private String code;

    /** 合同名称 */
    private String name;

    /** 合同类型：未指定默认 OTHER；由 web-options 下发 */
    private ContractType contractType;

    /** 合同性质：未指定默认 MASTER；由 web-options 下发 */
    private ContractNature contractNature;

    /** 原始 PDF 访问地址（签署原件扫描件，与附件分开维护） */
    private String originPdfUrl;

    /** 甲方组织 ID（md_org.id，org_type = COMPANY）；创建后不可修改 */
    private Long partyAOrgId;

    /** 乙方类型：SUPPLIER 供应商 / CUSTOMER 客户；创建后不可修改 */
    private PartyBType partyBType;

    /** 乙方 ID（SUPPLIER 时引用 md_supplier.id，CUSTOMER 时引用 md_customer.id）；创建后不可修改 */
    private Long partyBId;

    /** 签订日期 */
    private LocalDate signDate;

    /** 生效日期 */
    private LocalDate startDate;

    /** 到期日期：不早于生效日期 */
    private LocalDate endDate;

    /** 合同金额 */
    private BigDecimal amount;

    /** 备注 */
    private String remark;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 聚合乐观锁版本号：更新（含仅改附件）必须回传列表/详情拿到的值 */
    private Integer version;

    /** 乙方类型：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum PartyBType {
        SUPPLIER("供应商"),
        CUSTOMER("客户"),
        ;

        private final String desc;
    }

    /** 合同类型：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum ContractType {
        PURCHASE("采购合同"),
        SALE("销售合同"),
        SERVICE("服务合同"),
        OTHER("其他"),
        ;

        private final String desc;
    }

    /** 合同性质：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum ContractNature {
        MASTER("主合同"),
        SUPPLEMENT("补充协议"),
        FRAMEWORK("框架协议"),
        OTHER("其他"),
        ;

        private final String desc;
    }
}
