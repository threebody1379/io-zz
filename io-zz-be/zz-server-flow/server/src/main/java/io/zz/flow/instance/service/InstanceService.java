package io.zz.flow.instance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.processor.instance.InstanceProcessor;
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
 * 流程实例（申请单）服务：动作统一分发、查询与运行期编排。
 * <p>
 * 流程状态以 Flowable 引擎为准：发起 / 撤销等「外部主动发起」的动作由
 * {@link #process(ProcessReq)} 按 {@link InstanceProcessor.Action} 分发到对应 processor，
 * 本接口只保留查询、动作分发入口与供 processor / 运行时补偿任务复用的内部编排方法
 * （终态回填、表单回写、待办与抄送同步）。请求/返回模型一律定义在接口内部，
 * Controller 只定义自己的 HTTP 请求体并 toProcessReq() 转换。
 */
public interface InstanceService {

    IPage<InstanceDTO> page(PageReq pageReq);

    List<InstanceDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 动作统一入口：按 Action 加载实例后取对应处理器，处理器共用同一个 ProcessContext。
     * <p>
     * 所有动作在同一个事务内执行，处理器抛错整体回滚；发起（START）尚无实例可加载。
     */
    InstanceProcessor.ProcessResult process(ProcessReq req);

    /**
     * 结束流程实例（内部编排）：回填终态与结束时间。
     * <p>
     * 供审批办理（同意走完流程 / 驳回）与撤销时调用，调用方需保证流程实例在引擎中已终止。
     *
     * @param instanceId 流程实例ID
     * @param status     终态：APPROVED / REJECTED / CANCELLED
     */
    void finish(Long instanceId, Instance.Status status, WebOperator operator);

    /**
     * 新增 / 局部更新流程实例（内部编排，标准 upsert）。
     * <p>
     * 只写 {@link UpsertReq#getInstance()} 中非 null 的字段：表单回写只需传 id + formData，
     * 模板快照、状态等字段保持不变；updateById 忽略 null，不能靠本方法把已有字段显式置空。
     * 实例通常由发起动作（START）创建，经本方法新增时需自带申请单号 / 标题 / 模板 / 状态等必填快照。
     * <p>
     * 实际写入成功后在事务提交后发送 {@code INSTANCE_UPSERTED} 事件（携带变更前后快照）；
     * 只有 id、没有可写字段时不写库也不发事件。
     */
    UpsertDTO upsert(UpsertReq req);

    /**
     * 同步流程实例的活跃任务为待办记录（内部编排，按 flowableTaskId 幂等）。
     * <p>
     * 发起时与每次审批推进后调用，保证新节点立即生成对应待办。
     * 调用方传入已加载的实例实体（含 id 与 flowableProcessInstanceId），避免按 id 重复查询；
     * 仅持有 id 的场景（如发起）可复用 upsert 返回的完整实体或自行 getById 构造。
     */
    void syncTasks(Instance instance, WebOperator operator);

    /**
     * 按引擎当前候选人重新对齐未办理的待办（内部编排，组织变动补偿）。
     * <p>
     * 会签节点到达时一次性生成待办，之后主管/角色成员变化不会自动跟随：
     * 由运行时补偿任务 / iam 组织变更事件按租户定点调用，补建新增候选人、取消已不在候选人中的未办理待办。
     * 同 {@link #syncTasks(Instance, WebOperator)}，传入已加载实体避免重复查询。
     */
    void reconcileTasks(Instance instance, WebOperator operator);

    /**
     * 同步流程实例的抄送记录（内部编排，按「已流经的抄送节点 + 抄送人」幂等）。
     * <p>
     * 发起时与每次审批推进后调用，保证「抄送我的」随流程推进即时可见；
     * 未到达的（未执行）抄送节点不产生记录。同 {@link #syncTasks(Instance, WebOperator)}，传入已加载实体。
     */
    void syncCcs(Instance instance, WebOperator operator);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 流程模板ID */
        Long templateId;
        /** 申请单号（精确匹配） */
        String code;
        /** 引擎流程实例ID（精确匹配；引擎事件补偿按引擎实例反查申请单） */
        String flowableProcessInstanceId;
        /** 申请标题（模糊匹配） */
        @CriteriaField(field = "title", operator = Operator.LIKE)
        String titleLike;
        /** 实例状态 */
        Instance.Status status;
        /** 发起人ID */
        Long applicantPersonId;
        /**
         * 实例ID游标：查询 id 大于该值的记录
         * @description 供运行时补偿任务分批轮转扫描使用
         */
        @CriteriaField(field = "id", operator = Operator.GT)
        Long idGt;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        /** 是否装配审批任务流水（详情页传 true） */
        @CriteriaField(ignore = true)
        Boolean needTasks;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Instance, Long>> orderByAsc;

        public QueryWrapper<Instance> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Instance.class);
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
     * 实例动作请求：所有动作共用一套入参。
     * <p>
     * 只有定位实例与分发动作需要的字段放在这里，各动作自己的业务参数统一放 {@link #params}，
     * 由处理器自行解析（新增动作不需要改请求模型）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        /** 动作（必填） */
        InstanceProcessor.Action action;
        /** 流程实例ID（发起时无需传） */
        Long id;
        /** 动作参数：处理器按需解析 */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /** 待写入实例：id 为空=新增，非空=局部更新（只落非 null 字段） */
        Instance instance;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        InstanceDTO instance;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class StartDTO {
        InstanceDTO instance;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CancelDTO {
        InstanceDTO instance;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class InstanceDTO extends Instance {

        /**
         * 审批任务流水（按办理顺序；needTasks=true 时装配）
         */
        private List<InstanceTaskService.InstanceTaskDTO> tasks;

        public Set<Instance.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(Instance.Feature.values(), getFeature());
        }
    }
}
