package io.zz.flow.instance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.template.service.TemplateService;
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
 * 流程实例（申请单）服务：发起、查询、撤销。
 * <p>
 * 流程状态以 Flowable 引擎为准：发起时启动流程实例并落库申请单，审批推进/驳回/撤销时
 * 由 {@link InstanceTaskService} 与本服务同步 status。请求/返回模型一律定义在接口内部，
 * Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface InstanceService {

    IPage<InstanceDTO> page(PageReq pageReq);

    List<InstanceDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 可发起的流程列表：已启用、已发布（flowableDefId 存在）、非“只能系统发起”的模板。
     */
    List<TemplateService.TemplateDTO> startable();

    /**
     * 发起流程：校验模板 → 启动 Flowable 流程实例 → 落库申请单 → 同步首个节点待办。
     */
    StartDTO start(StartReq startReq);

    /**
     * 撤销申请：仅发起人本人、审批中的实例可撤销，终止 Flowable 流程实例并取消全部待办。
     */
    CancelDTO cancel(CancelReq cancelReq);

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
     * 更新实例表单快照（内部编排）：办理人节点按字段权限修改表单后调用。
     *
     * @param formData 合并后的完整表单数据
     */
    void updateFormData(Long instanceId, Map<String, Object> formData, WebOperator operator);

    /**
     * 同步流程实例的活跃任务为待办记录（内部编排，按 flowableTaskId 幂等）。
     * <p>
     * 发起时与每次审批推进后调用，保证新节点立即生成对应待办。
     */
    void syncTasks(Long instanceId, WebOperator operator);

    /**
     * 按引擎当前候选人重新对齐未办理的待办（内部编排，组织变动补偿）。
     * <p>
     * 会签节点到达时一次性生成待办，之后主管/角色成员变化不会自动跟随：
     * 由运行时补偿任务定期调用，补建新增候选人、取消已不在候选人中的未办理待办。
     */
    void reconcileTasks(Long instanceId, WebOperator operator);

    /**
     * 同步流程实例的抄送记录（内部编排，按「已流经的抄送节点 + 抄送人」幂等）。
     * <p>
     * 发起时与每次审批推进后调用，保证「抄送我的」随流程推进即时可见；
     * 未到达的（未执行）抄送节点不产生记录。
     */
    void syncCcs(Long instanceId, WebOperator operator);

    /**
     * 运行中实例涉及的租户ID（跨租户查询，供定时补偿任务按租户轮转）
     * <p>
     * 定时任务没有登录上下文，直接查会被租户隔离过滤成 {@code tenant_id = -1}，
     * 因此先跨租户取出「存在审批中实例」的租户，再逐个租户切换上下文处理。
     *
     * @return 租户ID去重列表（无审批中实例时返回空列表）
     */
    List<Long> runningTenantIds();

    /**
     * 按引擎流程实例ID反查所属租户（跨租户查询，供引擎事件补偿定位租户）
     *
     * @param flowableProcessInstanceId Flowable 流程实例ID
     * @return 租户ID；找不到（非本服务实例或已清理）返回 null
     */
    Long tenantIdOfProcessInstance(String flowableProcessInstanceId);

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
        Long applicantId;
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

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class StartReq {
        /** 流程模板ID（必须已启用且已发布） */
        Long templateId;
        /** 申请标题 */
        String title;
        /** 表单数据（同时作为流程变量，供条件分支表达式使用） */
        Map<String, Object> formData;
        WebOperator operator;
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
    class CancelReq {
        /** 流程实例ID */
        Long id;
        WebOperator operator;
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
