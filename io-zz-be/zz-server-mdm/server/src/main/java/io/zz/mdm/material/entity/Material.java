package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 物料主档。租户隔离，status 启停，不物理删除。
 * 条码独立成表（md_material_barcode），本表不冗余；长宽高体积重量口径见字段注释。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material", autoResultMap = true)
public class Material extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 {@link #SEQNO_SCENE} 取号 */
    public static final String SEQNO_SCENE = "MD_MATERIAL";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 物料编码：租户内唯一，创建后不可变（未传时由 infra 发号器按场景 {@link #SEQNO_SCENE} 生成） */
    private String code;

    private String name;

    private String spec;

    /** 来源编码（如 自产 / 外购；码表未定，先按字符串存储） */
    private String source;

    /** 危化等级：由 web-options 下发，前端只做展示映射 */
    private HazardLevel hazardLevel;

    /** 长（mm） */
    private BigDecimal length;

    /** 宽（mm） */
    private BigDecimal width;

    /** 高（mm） */
    private BigDecimal height;

    /** 体积（cm³），独立维护，不由长宽高自动推导 */
    private BigDecimal volume;

    /** 重量（kg），口径为「1 个基础计量单位」的净重 */
    private BigDecimal weight;

    private MaterialType materialType;

    /** 所属分类 md_category.id（type = MATERIAL） */
    private Long categoryId;

    /** 品牌 md_brand.id；NULL 表示未指定品牌 */
    private Long brandId;

    /** 基础计量单位 md_unit.code */
    private String baseUnitCode;

    /** 保质期（天），NULL 表示不管理 */
    private Integer shelfLifeDays;

    private EnableEnum status;

    /** 乐观锁版本号：更新（含仅改子表）必须回传列表/详情拿到的值 */
    private Integer version;

    /** 派生读：是否批次管理（feature 位表达，不建独立列） */
    public Boolean getBatchManaged() {
        return Feature.BATCH_MANAGED.isEnabled(getFeature());
    }

    /** 派生读：是否效期管理（feature 位表达，不建独立列） */
    public Boolean getExpiryManaged() {
        return Feature.EXPIRY_MANAGED.isEnabled(getFeature());
    }

    /**
     * 特性位：0/1 语义统一走基类 feature，不堆 boolean 字段。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        BATCH_MANAGED(1L << 0, "批次管理"),
        EXPIRY_MANAGED(1L << 1, "效期管理"),
        ;

        private final long mask;
        private final String desc;
    }

    /** 危化等级：常见危化分类码表，由 web-options 下发，可按业务调整。 */
    @Getter
    @AllArgsConstructor
    public enum HazardLevel {
        NON_HAZARDOUS("非危化品"),
        EXPLOSIVE("爆炸品"),
        FLAMMABLE_GAS("易燃气体"),
        FLAMMABLE_LIQUID("易燃液体"),
        FLAMMABLE_SOLID("易燃固体"),
        OXIDIZING("氧化剂"),
        ORGANIC_PEROXIDE("有机过氧化物"),
        TOXIC("毒害品"),
        RADIOACTIVE("放射性物品"),
        CORROSIVE("腐蚀品"),
        ;

        private final String desc;
    }

    /** 物料类型：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum MaterialType {
        RAW("原料", false),
        WIP("半成品", false),
        FG("成品", false),
        PACK("包材", false),
        CONSUMABLE("耗材", false),
        VIRTUAL("虚拟", true),
        ;

        private final String desc;
        /** 是否虚拟交付：SKU 的履约方式缺省与 deliverCode 校验统一读取本属性，禁止散落 == VIRTUAL 硬编码 */
        private final boolean virtual;
    }
}
