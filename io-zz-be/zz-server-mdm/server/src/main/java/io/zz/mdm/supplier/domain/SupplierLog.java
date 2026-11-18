package io.zz.mdm.supplier.domain;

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
 * 供应商变更日志（append-only）：仅实际发生变更时追加一条，保存字段级 diff 与前后快照。
 * 无 tenant_id，靠 supplier_id 间接隔离（查询必须经主表校验归属）；无 modifier* 列。
 * 快照中的 taxNo、联系人 phone / email、银行账户 accountNo 必须先按 MaskType 掩码再序列化。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_supplier_log", autoResultMap = true)
public class SupplierLog extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long supplierId;

    /** 变更动作：CREATE / UPDATE */
    private String action;

    /** 变更字段名数组（含 contacts / banks / attachments 等子表键） */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<String> changedFields;

    /** 变更前快照（JSON，敏感字段已掩码；创建时为空） */
    private String oldValue;

    /** 变更后快照（JSON，敏感字段已掩码） */
    private String newValue;
}
