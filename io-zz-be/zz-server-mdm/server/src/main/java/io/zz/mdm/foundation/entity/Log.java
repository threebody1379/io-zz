package io.zz.mdm.foundation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * MDM 通用变更日志（append-only）：每次主档实际变更追加一条，保存人类可读摘要与前后快照。
 * 物料日志与供应商日志合并至此，ref_type 区分归属对象类型。
 * 无 tenant_id，靠 ref_type + ref_id 间接隔离（查询接口必须经主表校验归属）；无 modifier* 列。
 * 快照中的敏感字段（如 taxNo、phone、email、accountNo）必须先按 MaskType 掩码再序列化。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_log", autoResultMap = true)
public class Log extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 归属对象类型：MATERIAL / SUPPLIER */
    private RefType refType;

    /** 归属对象ID（material_id / supplier_id） */
    private Long refId;

    /** 变更动作：CREATE / UPDATE */
    private String action;

    /** 变更摘要（人类可读，敏感字段已掩码） */
    private String summary;

    /** 变更前快照（JSON，敏感字段已掩码；创建时为空） */
    private String oldValue;

    /** 变更后快照（JSON，敏感字段已掩码） */
    private String newValue;
}
