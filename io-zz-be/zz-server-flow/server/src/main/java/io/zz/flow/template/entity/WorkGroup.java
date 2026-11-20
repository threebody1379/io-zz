package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 工作组（用户组）：流程设计器「审批人规则 = 工作组」时选中的审批人分组。
 * <p>
 * 与 iam 组织/角色解耦：组由流程模块自行维护，成员多对多见 {@link WorkGroupMember}，
 * 设计态只记录组ID，运行期由 {@code WflowAssigneeExpression#usersOfGroups} 展开为候选用户，
 * 因此改组不会影响已发布的流程定义，也不会产生 Flowable 组身份（不使用 candidateGroups）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_work_group", autoResultMap = true)
public class WorkGroup extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 工作组编码（租户内唯一，创建后不可修改）
     */
    private String code;

    /**
     * 工作组名称
     */
    private String name;

    /**
     * 工作组说明
     */
    private String description;

    /**
     * 显示顺序（升序）
     */
    private Integer priority;

    /**
     * 状态：ENABLE / DISABLE（仅启用的工作组参与审批人解析）
     */
    private EnableEnum status;

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }
}
