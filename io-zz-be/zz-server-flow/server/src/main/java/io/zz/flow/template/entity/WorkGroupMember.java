package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 工作组成员（用户与工作组多对多）。
 * <p>
 * 与 {@link WorkGroup} 一对多，成员随主表 upsert 全量覆盖（删旧插新）；
 * 表带 tenant_id 与主表一致，便于运行期解析审批人时保持租户隔离。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_work_group_member", autoResultMap = true)
public class WorkGroupMember extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属工作组ID（flow_work_group.id）
     */
    private Long groupId;

    /**
     * 成员人员ID（iam_account.id）
     */
    private Long personId;

    /**
     * 成员姓名快照（列表/详情直接展示，避免跨服务取名）
     */
    private String personName;
}
