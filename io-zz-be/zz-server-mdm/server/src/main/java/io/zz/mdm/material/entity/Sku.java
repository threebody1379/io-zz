package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * SKU 主数据（库存量单位）。一个物料可关联多个 SKU，material_id 必填且指向启用物料。
 * 租户隔离，status 启停，不物理删除；SKU 继承物料的基础单位，不重复维护计量单位。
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

    /** SKU 分类 md_category.id（type = SKU）；NULL 表示未分类 */
    private Long categoryId;

    /** 品牌 md_brand.id，由物料或 SKU 直接指定；NULL 表示未指定品牌 */
    private Long brandId;

    /** 销售规格，如「黑色/256G」；空串由 service 规范化为 NULL */
    private String spec;

    /** SKU 条码：租户内可空唯一，空串由 service 规范化为 NULL */
    private String barcode;

    /** 备注 */
    private String remark;

    private EnableEnum status;

    /** 乐观锁版本号：更新必须携带列表/详情返回的值 */
    private Integer version;
}
