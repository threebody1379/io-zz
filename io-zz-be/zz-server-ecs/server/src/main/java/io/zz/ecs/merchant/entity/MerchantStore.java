package io.zz.ecs.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 门店：隶属于 {@link Merchant} 的实际经营地点，一商户可有多门店。
 * <p>
 * {@link #code} 是门店编码（唯一、创建后不可变），同时用于线下支付：下单支付时作为
 * 渠道门店号透传（微信 {@code store_info.id} / 支付宝 {@code store_id}）；支付单只存门店ID，
 * 渠道报文按 ID 回查本档案取编码与名称。
 * <p>
 * 地址结构对齐 {@code member_address}（省/市/区/镇 + region code + detail）；
 * 门店能力（自提 / 配送）用 {@link Feature} 特性位，不新增 boolean 字段。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "merchant_store", autoResultMap = true)
public class MerchantStore extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属商户ID（merchant.id），创建后不可变 */
    private Long merchantId;

    /** 门店编码（唯一，创建后不可变；线下支付渠道门店号，创建时留空由系统生成） */
    private String code;

    /** 门店名称 */
    private String name;

    /** 门头图 / Logo URL */
    private String logo;

    /** 门店联系人（店长 / 门店负责人） */
    private String contactName;

    /** 门店联系电话 */
    private String phone;

    /** 营业时间（如 09:00-22:00，多时段用逗号分隔） */
    private String businessHours;

    /** 省 */
    private String province;

    /** 省编码（region.code） */
    private String provinceCode;

    /** 市 */
    private String city;

    /** 市编码（region.code） */
    private String cityCode;

    /** 区/县 */
    private String district;

    /** 区/县编码（region.code） */
    private String districtCode;

    /** 镇/乡/街道（选填） */
    private String town;

    /** 镇编码（region.code，选填） */
    private String townCode;

    /** 详细地址（门牌号 / 街道） */
    private String detail;

    /** 经度（WGS84，选填） */
    private BigDecimal longitude;

    /** 纬度（WGS84，选填） */
    private BigDecimal latitude;

    /** 高德 POI ID（地图选点选中具体地点时有值） */
    private String poiId;

    /** POI 名称（地图选点选中的地点名，用于展示与检索） */
    private String poiName;

    /** 门店说明 */
    private String description;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余自商户，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 特性位：门店能力，不要加 boolean 字段。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        SELF_PICKUP(1L << 0, "支持自提"),
        DELIVERY(1L << 1, "支持配送"),
        ;
        private final long mask;
        private final String desc;
    }
}
