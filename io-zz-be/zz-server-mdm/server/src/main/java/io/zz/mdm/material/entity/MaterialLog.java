package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.InsertEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 物料主档变更日志（append-only）：每次 upsert 追加一条，保存字段级 diff 与前后快照。
 * 无 tenant_id，靠 material_id 间接隔离（查询接口必须经主表校验归属）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material_log", autoResultMap = true)
public class MaterialLog extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long materialId;

    /** 变更类型：CREATE / UPDATE */
    private String action;

    /** 发生变化的字段名（含 barcodes / attrValues / unitConversions / attachments 这类子表键） */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<String> changedFields;

    /** 变更前快照（JSON，创建时为空） */
    private String oldValue;

    /** 变更后快照（JSON） */
    private String newValue;
}
