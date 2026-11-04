package io.zz.ecs.merchant.entity;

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

/**
 * 商户主体：结算 / 资质 / 组织归属，一个商户下可挂多个 {@link MerchantStore}（门店）。
 * <p>
 * {@link #code} 是商户编码（唯一、创建后不可变），不再作为线下支付渠道的门店号；
 * 门店号统一取 {@code merchant_store.code}，见 {@link MerchantStore#getCode()}。
 * <p>
 * 经营地点、门头图、营业时间、门店能力位等属性全部归门店；本表只保留主体资料与主体联系人。
 * 订单 / 支付单同时存 {@code merchant_id} 与 {@code store_id}：前者用于归属与结算，后者用于履约与对账。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "merchant", autoResultMap = true)
public class Merchant extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 商户编码（唯一，创建后不可变；创建时留空由系统生成） */
    private String code;

    /** 商户名称 */
    private String name;

    /** 商户类型，见 {@link Type} */
    private Type type;

    /** 商户联系人（主体联系人，门店联系人见 MerchantStore.contactName） */
    private String contactName;

    /** 商户联系电话 */
    private String phone;

    /** 商户说明 */
    private String description;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 商户类型：自营 / 入驻 / 其它。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        SELF("自营"),
        JOIN("入驻"),
        OTHER("其它"),
        ;
        private final String desc;
    }
}
