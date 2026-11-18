package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 物料条码：从属物料、随物料 upsert 全量维护，但按「可独立检索」处理——建 tenant_id 并用
 * {@code uk(tenant_id, code)} 在数据库层保证租户内跨物料唯一（扫码反查是主数据的主要消费方式）。
 * <p>
 * 每个物料最多一条主条码由服务层保证（MySQL 无部分唯一索引）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material_barcode", autoResultMap = true)
public class MaterialBarcode extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long materialId;

    /** 条码值：租户内跨物料唯一 */
    private String code;

    private BarcodeTypeEnum type;

    /**
     * 该条码对应的计量单位（md_unit.code）：必须等于物料基础单位，或已在该物料配置换算的辅助单位。
     * 扫码后数量按 1 个该单位 → factor 基础单位折算。
     */
    private String unitCode;

    /** 是否主条码，每个物料最多一条 */
    private Boolean isPrimary;

    /** 条码编码体系。 */
    @Getter
    @AllArgsConstructor
    public enum BarcodeTypeEnum {
        EAN13("EAN-13"),
        UPC("UPC"),
        INTERNAL("内部码"),
        OTHER("其它"),
        ;

        private final String desc;
    }
}
