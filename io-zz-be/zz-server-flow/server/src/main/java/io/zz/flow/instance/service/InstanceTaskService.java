package io.zz.flow.instance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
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

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 流程审批任务（办理记录）服务：动作统一分发、待办/已办查询与任务表统一写入。
 * <p>
 * 审批办理 / 转交 / 委托 / 加签 / 超时处理等动作由 {@link #process(ProcessReq)} 按
 * {@link InstanceTaskProcessor.Action} 分发到对应 processor；任务表的所有写入（processor 与
 * 运行时同步器）一律收敛到 {@link #upsert(UpsertReq)}，由它在事务提交后发送数据变更事件。
 * 请求/返回模型一律定义在接口内部，Controller 只定义自己的 HTTP 请求体并 toProcessReq() 转换。
 */
public interface InstanceTaskService {

    IPage<InstanceTaskDTO> page(PageReq pageReq);

    List<InstanceTaskDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 新增 / 局部更新审批任务（内部编排，标准 upsert）。
     * <p>
     * 所有 processor 与运行时同步器对 {@code flow_instance_task} 的写入都走本方法：
     * 只在真的写入成功时发送 {@code INSTANCE_TASK_UPSERTED} 事件（事务提交后），
     * 事件体携带变更前后快照；并发下 CAS 条件未命中时不写库也不发事件。
     * <p>
     * 新增传完整任务快照（id 为空，创建 / 修改人由本方法按 operator 补齐）；更新传 id +
     * {@link UpsertReq#getTask()} 中非 null 的字段做局部更新（{@code updateById} 忽略 null，
     * 不能靠它把已有字段显式置空）。需要 CAS 条件或显式置空时改传 {@link UpsertReq#getPatch()}：
     * patch 里声明 set / eq，服务统一补 id 条件与修改人。
     */
    UpsertDTO upsert(UpsertReq req);

    /**
     * 动作统一入口：按 Action 加载待办后取对应处理器，处理器共用同一个 ProcessContext。
     * <p>
     * 所有动作在同一个事务内执行，处理器抛错整体回滚；{@link InstanceTaskProcessor.Action#TIMEOUT}
     * 等实例级动作按 {@link ProcessReq#instanceId} 处理整批待办，不预加载单个任务。
     */
    InstanceTaskProcessor.ProcessResult process(ProcessReq req);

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
        Long assigneePersonId;
        /** 委托人ID（查「我委托出去的」待办） */
        Long ownerPersonId;
        /** 创建时间早于（超时任务按最小限时窗口预筛 PENDING 待办） */
        @CriteriaField(field = "create_time", operator = Operator.LT)
        LocalDateTime createTimeLt;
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

    /**
     * 任务动作请求：所有动作共用一套入参。
     * <p>
     * 只有定位单据与分发动作需要的字段放在这里，各动作自己的业务参数统一放 {@link #params}，
     * 由处理器自行解析（新增动作不需要改请求模型）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        /** 动作（必填） */
        InstanceTaskProcessor.Action action;
        /** 审批任务ID（flow_instance_task.id；TIMEOUT 不传） */
        Long id;
        /** 流程实例ID（TIMEOUT 等实例级动作按实例定位） */
        Long instanceId;
        /** 动作参数：处理器按需解析 */
        Map<String, Object> params;
        WebOperator operator;
    }

    /**
     * upsert 请求（内部编排，不暴露 HTTP 端点，故可携带进程内的 patch 回调）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /** 待写入任务：id 为空=新增（完整快照），非空=局部更新 */
        InstanceTask task;
        WebOperator operator;
        /**
         * 带条件 / 显式置空的局部更新：在「id = task.id」之外追加 set 与 CAS 条件。
         * <p>
         * 非空时更新内容完全由 patch 声明（task 只用于定位），服务统一补修改人；
         * 用于「仅 PENDING 才能撤回加签」「解除委托要把 owner 置回 null」等场景。
         */
        Consumer<LambdaUpdateWrapper<InstanceTask>> patch;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        /** 变更后的任务快照（CAS 未命中时为库中现值） */
        InstanceTaskDTO task;
        /** 本次是否真的写入（决定要不要发事件，也供调用方做并发判断） */
        boolean changed;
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
    class TransferDTO {
        /** 目标人收到的待办 */
        InstanceTaskDTO task;
        /** 目标受理人姓名 */
        String assigneePersonName;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class DelegateDTO {
        /** 委托 / 解除后的待办 */
        InstanceTaskDTO task;
        /** 委托人姓名（解除委托后为空：待办已回到委托人手里） */
        String ownerPersonName;
        /** 当前受理人姓名（代办时是代办人，解除后是委托人） */
        String assigneePersonName;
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
