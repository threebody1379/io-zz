package io.zz.flow.instance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程审批任务（办理记录）服务：待办/已办查询与审批办理。
 * <p>
 * 审批办理（同意 / 驳回）以 Flowable 引擎推进或终止流程，并更新本表状态留痕；
 * 请求/返回模型一律定义在接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface InstanceTaskService {

    IPage<InstanceTaskDTO> page(PageReq pageReq);

    List<InstanceTaskDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 审批办理：同意（办结任务推进流程）/ 驳回（终止流程实例）。
     * <p>
     * 指定审批人的任务仅本人可办；公共待办（未指定审批人）任一登录用户可签收办理。
     * 同一 Flowable 任务的其余候选待办在办结后置为取消；流程走完时实例置为已通过，
     * 驳回时实例置为已驳回并取消其余待办。
     */
    ApproveDTO approve(ApproveReq approveReq);

    /**
     * 转交待办：把本人未办理的待办转交给指定人员。
     * <p>
     * 转交是「原地改派」：记录归属改为目标人，转出人不再看到该待办；
     * 会签节点转交是「替换名额」而非加人，审批记录总数与会签阈值都不变。
     *
     * @param req 转交请求（任务ID + 目标受理人）
     * @return 目标人的待办记录
     */
    TransferDTO transfer(TransferReq req, WebOperator operator);

    /**
     * 委托（代办）：把本人未办理的待办委托给指定人员代为办理。
     * <p>
     * 引擎侧走 {@code delegateTask}（owner=委托人，assignee=代办人，delegationState=PENDING），
     * 本表原地改派受理人并把委托人记入 owner：不新增记录，会签阈值与顺序轮次都不变，
     * 代办人办结后仍可追溯到委托人。
     *
     * @param req      委托请求（任务ID + 代办人 + 说明）
     * @param operator 操作人（必须是当前受理人）
     * @return 代办人收到的待办
     */
    DelegateDTO delegate(DelegateReq req, WebOperator operator);

    /**
     * 解除委托：代办人退回 / 委托人收回，待办回到委托人。
     * <p>
     * 引擎侧 {@code resolveTask}（assignee 回到 owner），本表受理人改回委托人并清空委托信息。
     *
     * @param req      解除请求（任务ID + 说明）
     * @param operator 操作人（委托人本人或代办人）
     * @return 回到委托人手里的待办
     */
    DelegateDTO undelegate(UndelegateReq req, WebOperator operator);

    /**
     * 加签：在当前审批节点追加加签人，节点需全员同意后才办结推进。
     * <p>
     * 不新增引擎任务，只在同一 flowableTaskId 下追加 PENDING 记录（sign_type 标识加签类型）：
     * 前加签（加签人先审）、后加签（本人先审）、并行加签（同时审）。
     * 加签人不在引擎候选人中，不参与「按候选人重新对齐待办」的补偿。
     *
     * @param req      加签请求（任务ID + 加签人集合 + 加签类型）
     * @param operator 操作人（必须是当前受理人）
     * @return 加签产生的待办
     */
    AddSignDTO addSign(AddSignReq req, WebOperator operator);

    /**
     * 撤回加签：撤回本节点尚未办理的加签待办（加签发起人或加签人本人可撤回）。
     * <p>
     * 只改业务记录状态（置为「已取消」），不动引擎任务；加签人已办理的记录不可撤回。
     * 撤回后节点通过口径随之回退：没有加签人时恢复按节点策略统计（或签一人办结即可）。
     *
     * @param req      撤回请求（节点记录ID + 可选加签人 + 原因）
     * @param operator 操作人（加签发起人或加签人本人）
     * @return 被撤回的加签待办 + 节点是否仍有加签人
     */
    CancelSignDTO cancelSign(CancelSignReq req, WebOperator operator);

    /**
     * 处理审批超时（内部编排）：按节点 approvalPolicy.timeout 扫描待办，超过限时后
     * 自动通过（TO_PASS）/ 自动驳回（TO_REFUSE）/ 催办（NOTIFY，当前无消息通道，跳过）。
     * <p>
     * 已办理的待办不会再被扫描到，天然幂等；由运行时补偿任务按固定间隔调用。
     *
     * @param instanceId 流程实例ID
     * @param operator   操作人（自动处理留痕的创建人）
     * @return 本次处理的待办数
     */
    int applyTimeouts(Long instanceId, WebOperator operator);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 流程实例ID */
        Long instanceId;
        /** 任务状态 */
        InstanceTask.Status status;
        /** 办理动作 */
        InstanceTask.Action action;
        /** 审批人ID（精确匹配；不传则查全部，需配合 mine 使用） */
        @CriteriaField(ignore = true)
        Long assigneeId;
        /** 委托人ID（查「我委托出去的」待办） */
        Long ownerId;
        /**
         * 是否只看“我的”：assignee = 当前用户，或公共待办（assignee 为空，任一用户可签收）。
         * <p>
         * 该语义是 OR 条件，无法用 @CriteriaField 表达，由 ServiceImpl 手工拼接（见实现）。
         */
        @CriteriaField(ignore = true)
        Boolean mine;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        /** 是否装配流程实例摘要（列表/详情展示申请信息） */
        @CriteriaField(ignore = true)
        Boolean needInstance;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<InstanceTask, Long>> orderByAsc;

        public QueryWrapper<InstanceTask> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, InstanceTask.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ApproveReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 办理动作：APPROVED 同意 / REJECTED 驳回 */
        InstanceTask.Action action;
        /** 审批意见（驳回时建议填写） */
        String comment;
        /**
         * 办理人节点允许修改的表单字段值（字段编码 → 值）
         * @description 仅节点配置了 EDIT / REQUIRED 权限的字段生效，其余忽略；
         * 修改值合并进实例表单快照并写入流程变量，供后续条件分支使用
         */
        Map<String, Object> formData;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ApproveDTO {
        InstanceTaskDTO task;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TransferReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 目标受理人ID */
        Long targetUserId;
        /** 转交原因 */
        String comment;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TransferDTO {
        /** 目标人收到的待办 */
        InstanceTaskDTO task;
        /** 目标受理人姓名 */
        String assigneeName;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DelegateReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 代办人ID */
        Long targetUserId;
        /** 委托说明 */
        String comment;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UndelegateReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 解除原因（代办人退回 / 委托人收回） */
        String comment;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DelegateDTO {
        /** 委托 / 解除后的待办 */
        InstanceTaskDTO task;
        /** 委托人姓名（解除委托后为空：待办已回到委托人手里） */
        String ownerName;
        /** 当前受理人姓名（代办时是代办人，解除后是委托人） */
        String assigneeName;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AddSignReq {
        /** 审批任务ID（flow_instance_task.id） */
        Long id;
        /** 加签人ID（可多人） */
        List<Long> userIds;
        /** 加签类型：BEFORE 前加签 / AFTER 后加签 / PARALLEL 并行加签（不传按并行） */
        InstanceTask.SignType type;
        /** 加签说明 */
        String comment;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AddSignDTO {
        /** 加签产生的待办 */
        List<InstanceTaskDTO> tasks;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CancelSignReq {
        /** 审批任务ID（该节点的任意记录ID：原待办或加签待办） */
        Long id;
        /** 只撤回指定加签人ID（为空则撤回全部可撤回的加签） */
        List<Long> userIds;
        /** 撤回原因 */
        String comment;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CancelSignDTO {
        /** 已撤回的加签待办 */
        List<InstanceTaskDTO> tasks;
        /** 该节点是否仍有加签人（true 表示仍需全员同意才办结） */
        Boolean hasAddedSign;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class InstanceTaskDTO extends InstanceTask {

        /**
         * 所属流程实例摘要（needInstance=true 时装配，供列表/详情展示申请信息）
         */
        private InstanceService.InstanceDTO instance;

        /**
         * 当前节点的表单字段权限（仅待审批任务装配；办理人节点才有值）
         * @description 字段编码 → EDIT / REQUIRED / HIDDEN，未出现的字段为只读
         */
        private Map<String, String> formPermissions;

        public Set<InstanceTask.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(InstanceTask.Feature.values(), getFeature());
        }
    }
}
