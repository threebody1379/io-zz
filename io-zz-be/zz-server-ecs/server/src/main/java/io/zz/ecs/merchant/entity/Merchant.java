package io.zz.ecs.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 商户 / 门店：一商户对应一门店，{@link #code} 即门店编码。
 * <p>
 * 门店编码同时用于线下支付：下单支付时作为 {@code pay_order.store_no} 透传给渠道
 * （微信 {@code store_info.id} / 支付宝 {@code store_id}），因此编码创建后不可变。
 * <p>
 * 订单侧只存 {@code order.merchant_id}（不冗余编码 / 名称）：线下下单支付时按 ID 取本表编码对齐
 * {@code pay_order.store_no}，展示名称 / 编码时同样回查本表，避免改名后快照失真。
 * 门店地址结构对齐 {@code member_address}（省/市/区/镇 + region code + detail）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "merchant", autoResultMap = true)
public class Merchant extends UpsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 商户 / 门店编码（唯一，创建后不可变；创建时留空由系统生成） */
    private String code;

    /** 商户 / 门店名称 */
    private String name;

    /** 商户类型，见 {@link Type} */
    private Type type;

    /** 门头图 / Logo URL */
    private String logo;

    /** 联系人 */
    private String contactName;

    /** 联系电话 */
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
     * 商户类型：自营门店 / 入驻商户。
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
