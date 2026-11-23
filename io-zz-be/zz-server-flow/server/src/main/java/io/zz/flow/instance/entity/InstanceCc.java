package io.zz.flow.instance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 流程抄送记录（「抄送我的」）
 * <p>
 * 与 {@link Instance} 一对多：流程流经设计器中的抄送节点后，按该节点配置的抄送人生成一条记录。
 * 记录为派生数据（不参与审批推进），按 (instanceId, nodeId, ccPersonId) 幂等：
 * 发起与每次审批推进后重新同步，已存在的记录不重复插入。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_instance_cc", autoResultMap = true)
public class InstanceCc extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 流程实例ID
     */
    private Long instanceId;

    /**
     * 抄送节点ID（BPMN 元素ID，即设计器中的节点 id）
     */
    private String nodeId;

    /**
     * 抄送节点名称
     */
    private String nodeName;

    /**
     * 抄送人ID（iam 人员ID）
     */
    private Long ccPersonId;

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
