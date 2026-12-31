package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 计量单位主档。dimension 限定可换算范围。
 * 换算只在物料维度维护（md_material_unit_conversion，辅助单位 → 物料基础单位），单位表不再存默认换算，
 * 避免同一换算出现两个真源。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_unit", autoResultMap = true)
public class Unit extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_UNIT";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 单位编码，租户内唯一，如 PCS/BOX/KG/M（未传时由 infra 发号器按场景 {@link #SEQNO_SCENE} 生成） */
    private String code;

    private String name;

    private String symbol;

    private DimensionEnum dimension;

    /** 数量小数位，0 表示整数 */
    private Integer decimalPlaces;

    private EnableEnum status;

    /** 量纲：限定可换算范围，物料基础单位与辅助单位的 dimension 必须一致。 */
    @Getter
    @AllArgsConstructor
    public enum DimensionEnum {
        COUNT("计数"),
        WEIGHT("重量"),
        LENGTH("长度"),
        VOLUME("体积"),
        ;

        private final String desc;
    }
}
