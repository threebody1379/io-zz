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

import java.time.LocalDateTime;

/**
 * 流程审批任务（办理记录，与 {@link Instance} 一对多）
 * <p>
 * 与 Flowable 任务一一对应：发起与每次审批后按引擎活跃任务同步生成（按 flowableTaskId 幂等），
 * 驱动「待办审批 / 已办」列表。办理（同意 / 驳回）只更新状态留痕，不删除记录。
 * 审批人解析优先级：指定成员（assignee）→ 候选用户（每人一条）→ 无（公共待办，任一用户可签收办理）。
 * <p>
 * 委托（代办）与加签都不新增引擎任务：委托把 assignee 改给代办人、委托人记入 owner（引擎侧走
 * delegationState），加签在同一 flowableTaskId 下追加 PENDING 记录并强制全员同意。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_instance_task", autoResultMap = true)
public class InstanceTask extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 流程实例ID
     */
    private Long instanceId;

    /**
     * 流程节点ID（Flowable taskDefinitionKey）
     */
    private String nodeId;

    /**
     * 流程节点名称
     */
    private String nodeName;

    /**
     * Flowable 任务ID
     */
    private String flowableTaskId;

    /**
     * 审批人ID（公共待办为空，任一用户可签收办理）
     */
    private Long assigneePersonId;

    /**
     * 审批人姓名（办理时回填）
     */
    private String assigneePersonName;

    /**
     * 状态：PENDING 待审批 / DONE 已办理 / CANCELLED 已取消（他人已办或流程终止时置为取消）
     */
    private Status status;

    /**
     * 办理动作：APPROVED 同意 / REJECTED 驳回
     * @description 转交不改变记录归属之外的字段，转交痕迹见审批意见与修改人
     */
    private Action action;

    /**
     * 审批意见
     */
    private String comment;

    /**
     * 办理时间
     */
    private LocalDateTime dealTime;

    /**
     * 委托人ID（代办：任务原审批人；为空表示未委托）
     * @description 委托只改受理人不动记录数，会签阈值与顺序轮次都不受影响；
     * 链式委托保留最初的委托人，代办人办结后仍可追溯到委托人
     */
    private Long ownerPersonId;

    /**
     * 委托人姓名
     */
    private String ownerPersonName;

    /**
     * 接受委托时间
     */
    private LocalDateTime delegateTime;

    /**
     * 加签类型：非空表示该记录由加签产生（加签人为业务层追加的必审人，不占用引擎任务受理人）
     */
    private SignType signType;

    /**
     * 加签发起人ID
     */
    private Long signFromPersonId;

    /**
     * 加签发起人姓名
     */
    private String signFromPersonName;

    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("待审批"),
        DONE("已办理"),
        CANCELLED("已取消"),
        ;

        /**
         * 中文描述：web-options 直接取此值，与前端字典保持一致
         */
        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Action {
        APPROVED("同意"),
        REJECTED("驳回"),
        ;

        /**
         * 中文描述：web-options 直接取此值，与前端字典保持一致
         */
        private final String desc;
    }

    /**
     * 加签类型：决定加签人与原审批人的先后顺序，加签记录一律要求全员同意后才办结节点
     */
    @Getter
    @AllArgsConstructor
    public enum SignType {
        BEFORE("前加签"),
        AFTER("后加签"),
        PARALLEL("并行加签"),
        ;

        /**
         * 中文描述：web-options 直接取此值，与前端字典保持一致
         */
        private final String desc;
    }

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
