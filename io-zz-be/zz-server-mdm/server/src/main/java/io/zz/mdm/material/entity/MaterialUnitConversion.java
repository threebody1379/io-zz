package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

/**
 * 物料单位换算：只维护「辅助单位 → 物料基础单位」单向行，目标单位恒为物料的 baseUnitCode，因此不落库。
 * 语义为 1 from_unit_code = factor 基础单位。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material_unit_conversion", autoResultMap = true)
public class MaterialUnitConversion extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long materialId;

    /** 辅助单位编码（md_unit.code），目标单位恒为物料基础单位 */
    private String fromUnitCode;

    /** 换算系数，服务层校验 > 0：1 fromUnitCode = factor 基础单位 */
    private BigDecimal factor;
}
