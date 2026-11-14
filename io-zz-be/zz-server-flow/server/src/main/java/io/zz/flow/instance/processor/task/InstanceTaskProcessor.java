package io.zz.flow.instance.processor.task;

import io.zz.flow.instance.processor.task.impl.AddSignTaskProcessor;
import io.zz.flow.instance.processor.task.impl.ApproveTaskProcessor;
import io.zz.flow.instance.processor.task.impl.CancelSignTaskProcessor;
import io.zz.flow.instance.processor.task.impl.DelegateTaskProcessor;
import io.zz.flow.instance.processor.task.impl.TimeoutTaskProcessor;
import io.zz.flow.instance.processor.task.impl.TransferTaskProcessor;
import io.zz.flow.instance.processor.task.impl.UndelegateTaskProcessor;
import io.zz.flow.instance.service.InstanceTaskService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.Optional;

/**
 * 流程审批任务动作处理器：每个 Action 一个 {@code @Component}，由 {@link InstanceTaskService#process} 按 Action 分发。
 * <p>
 * 与订单/售后动作 {@code io.zz.ecs.order.processor} 同一套范式：办理、转交、委托、加签等「外部主动发起」
 * 的动作各自独立成类；超时处理是运行时补偿任务驱动的内部动作，同样走 Action 分发，保证办理口径不分叉。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>入口（process）负责校验请求、按 {@link Action#isLoadTask()} 预加载待办与操作人，处理器只关心自己的动作；</li>
 *     <li>所有处理器共用 {@link ProcessContext}，整体运行在 process 的事务内；</li>
 *     <li>动作参数由处理器自己声明并解析（{@link ProcessContext#params(Class)}），新增参数不需要改公共请求模型；</li>
 *     <li>任务表写入一律走 {@code AbstractInstanceTaskProcessor} 的统一写入口，最终收敛到
 *         {@code InstanceTaskService#upsert}（统一补操作人并在事务提交后发变更事件）；
 *         实例侧写入走 {@code InstanceService} 的内部编排方法。</li>
 * </ul>
 */
public interface InstanceTaskProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        /** 动作 */
        private Action action;
        /** 入口按 id 预加载的待办（TIMEOUT 等实例级动作不加载任务） */
        private InstanceTaskService.InstanceTaskDTO task;
        /** 流程实例ID：实例级动作（超时处理）定位用 */
        private Long instanceId;
        /** 动作参数：请求体原样传入，处理器按需解析自己关心的字段 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        public InstanceTaskService.InstanceTaskDTO requireTask() {
            Zssert.checkNonNull(task, "审批任务不能为空");
            return task;
        }

        public Long requireInstanceId() {
            Zssert.checkNonNull(instanceId, "流程实例ID不能为空");
            return instanceId;
        }

        /** 解析本动作参数：只声明自己需要的字段，多余字段（action / id 等）自动忽略。 */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        /** 审批办理：同意（会签达阈值后推进）/ 驳回（终止流程实例） */
        APPROVE("审批办理", ApproveTaskProcessor.class, true),
        /** 转交：原地改派受理人，不新增记录、会签名额不变 */
        TRANSFER("转交待办", TransferTaskProcessor.class, true),
        /** 委托：引擎 delegateTask，owner 记委托人、assignee 改代办人 */
        DELEGATE("委托代办", DelegateTaskProcessor.class, true),
        /** 解除委托：引擎 resolveDelegation，受理人回到委托人 */
        UNDELEGATE("解除委托", UndelegateTaskProcessor.class, true),
        /** 加签：同一 flowableTaskId 下追加必审人 */
        ADD_SIGN("加签", AddSignTaskProcessor.class, true),
        /** 撤回加签：只取消本表尚未办理的加签记录，不动引擎任务 */
        CANCEL_SIGN("撤回加签", CancelSignTaskProcessor.class, true),
        /** 内部动作：按节点策略处理超时待办（由运行时补偿任务按实例ID驱动） */
        TIMEOUT("处理审批超时", TimeoutTaskProcessor.class, false),
        ;

        private final String desc;
        private final Class<? extends InstanceTaskProcessor> processor;
        /** 入口是否按 id 预加载待办：TIMEOUT 按 instanceId 处理整批待办 */
        private final boolean loadTask;
    }

    /**
     * 动作统一返回：成功标识 + 提示 + 动作结果。
     * <p>
     * 各动作的返回模型（ApproveDTO / TransferDTO / ...）差异较大，统一放 {@link #data}；
     * 既有 HTTP 端点通过 {@link #data(Class)} 取回强类型结果，新增动作不需要改返回模型。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final Boolean success;
        private final String msg;
        /** 动作结果（各动作自己的 DTO / 内部动作的处理数量） */
        private final Object data;

        public static ProcessResult success(Object data) {
            return ProcessResult.builder().success(true).data(data).build();
        }

        public static ProcessResult fail(String msg) {
            return ProcessResult.builder().success(false).msg(msg).build();
        }

        /** 按目标类型取动作结果：兼容端点与内部调用方复用。 */
        public <T> T data(Class<T> type) {
            Zssert.checkNonNull(type, "结果类型不能为空");
            return type.isInstance(data) ? type.cast(data) : JsonUtil.convert(data, type);
        }
    }
}
