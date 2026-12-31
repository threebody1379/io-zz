package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.mdm.material.entity.Material.MaterialType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.List;

/**
 * SKU 主数据（库存量单位）。一个物料可关联多个 SKU，material_id 必填且指向启用物料。
 * 租户隔离，status 启停，不物理删除；SKU 继承物料的基础单位，不重复维护计量单位。
 * materialType 冗余自物料（创建时复制、物料改类型时服务层同步），用于免 join 筛选。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_sku", autoResultMap = true)
public class Sku extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 {@link #SEQNO_SCENE} 取号 */
    public static final String SEQNO_SCENE = "MD_SKU";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** SKU 编码：租户内唯一，创建后不可变（未传时由 infra 发号器按场景 {@link #SEQNO_SCENE} 生成） */
    private String code;

    /** SKU 名称（必填） */
    private String name;

    /** 所属物料 md_material.id（必填，一个物料可有多个 SKU） */
    private Long materialId;

    /** 物料类型：冗余自 md_material.material_type，由服务端维护，前端不可指定 */
    private MaterialType materialType;

    /** SKU 分类 md_category.id（type = SKU）；NULL 表示未分类 */
    private Long categoryId;

    /** 品牌 md_brand.id，由物料或 SKU 直接指定；NULL 表示未指定品牌 */
    private Long brandId;

    /**
     * 推荐售价（元）：SKU 的静态参考价，不是实时成交价。
     * <p>
     * 促销价 / 渠道价 / 会员价等由销售域按渠道与时间维护，不落本表；本字段只作为主数据参考价下发。
     */
    private BigDecimal price;

    /** 主图 URL（OSS 等），空串由 service 规范化为 NULL */
    private String image;

    /** 销售规格，如「黑色/256G」；空串由 service 规范化为 NULL */
    private String spec;

    /** SKU 条码：租户内可空唯一，空串由 service 规范化为 NULL */
    private String barcode;

    /**
     * 支持的履约方式（{@link DeliveryType} 枚举列表，JSON 数组按枚举 name 持久化）。
     * <p>
     * 由服务端按物料类型生成并校验：新增未传时填 {@link #defaultDeliveryTypes(MaterialType)}；
     * 显式声明时必须是该缺省集合的子集且非空；物料类型变更后不在新集合内的声明重填为缺省。
     * 落库即完整，下游无需理解「空 = 缺省」的隐式规则。
     */
    @TableField(value = "delivery_methods", typeHandler = Jackson3TypeHandler.class)
    private List<DeliveryType> deliveryMethods;

    /**
     * 虚拟交付物业务编码：仅虚拟物料的 SKU 可填，实物 SKU 恒为空。
     * <p>
     * 语义上指向交付物主档的业务编码，本期只存不校验存在性；后续建 md_deliverable 时直接对接。
     */
    private String deliverCode;

    /** 备注 */
    private String remark;

    private EnableEnum status;

    /** 乐观锁版本号：更新必须携带列表/详情返回的值 */
    private Integer version;

    /** 物料类型对应的缺省履约方式（按枚举声明顺序，即优先级） */
    public static List<DeliveryType> defaultDeliveryTypes(MaterialType materialType) {
        return materialType != null && materialType.isVirtual()
                ? List.of(DeliveryType.VIRTUAL)
                : List.of(DeliveryType.EXPRESS, DeliveryType.PICKUP, DeliveryType.VERIFY);
    }

    /** 履约方式：SKU 的静态交付能力声明，用于主数据校验，非订单的动态选择 */
    @Getter
    @AllArgsConstructor
    public enum DeliveryType {
        EXPRESS("快递发货"),
        PICKUP("门店自提"),
        VERIFY("到店核销"),
        VIRTUAL("虚拟发货"),
        ;

        private final String desc;
    }
}
