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
 * 品牌主档：物料与 SKU 共用，按 tenant_id 隔离、status 启停，不物理删除。
 * 被启用的物料或 SKU 引用时禁止禁用。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_brand", autoResultMap = true)
public class Brand extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_BRAND";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 品牌编码：租户内唯一，创建后不可变（未传由 infra 发号器生成） */
    private String code;

    /** 品牌名称 */
    private String name;

    /** 备注（空串规范化为 NULL） */
    private String remark;

    private EnableEnum status;

    /** 乐观锁版本号：更新必须携带 */
    private Integer version;
}
