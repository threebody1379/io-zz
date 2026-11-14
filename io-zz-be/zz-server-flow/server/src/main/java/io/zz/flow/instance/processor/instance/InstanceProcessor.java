package io.zz.flow.instance.processor.instance;

import io.zz.flow.instance.processor.instance.impl.CancelInstanceProcessor;
import io.zz.flow.instance.processor.instance.impl.StartInstanceProcessor;
import io.zz.flow.instance.service.InstanceService;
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
 * 流程实例（申请单）动作处理器：每个 Action 一个 {@code @Component}，由 {@link InstanceService#process} 按 Action 分发。
 * <p>
 * 与订单/售后动作 {@code io.zz.ecs.order.processor} 同一套范式，只承载「外部主动发起」的动作
 * （发起 / 撤销）；待办同步、表单回写、终态回填等运行期编排仍是 {@link InstanceService} 的内部方法，
 * 供处理器与运行时补偿任务复用，不在此处开 Action。
 * <p>
 * 统一约定：
 * <ul>
 *     <li>入口（process）负责校验请求、按 {@link Action#isLoadInstance()} 预加载实例与操作人，处理器只关心自己的动作；</li>
 *     <li>所有处理器共用 {@link ProcessContext}，整体运行在 process 的事务内；</li>
 *     <li>动作参数由处理器自己声明并解析（{@link ProcessContext#params(Class)}），新增参数不需要改公共请求模型；</li>
 *     <li>实例写入一律走 {@code InstanceService} 的内部编排方法（finish / updateFormData / syncTasks ...）。</li>
 * </ul>
 */
public interface InstanceProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        /** 动作 */
        private Action action;
        /** 入口预加载的实例（发起时实例尚不存在，此处为空） */
        private InstanceService.InstanceDTO instance;
        /** 动作参数：请求体原样传入，处理器按需解析自己关心的字段 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        /** 取入口预加载的实例：发起时实例还不存在，不应调用本方法。 */
        public InstanceService.InstanceDTO requireInstance() {
            Zssert.checkNonNull(instance, "流程实例不能为空");
            return instance;
        }

        /** 解析本动作参数：只声明自己需要的字段，多余字段（action / id 等）自动忽略。 */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        /** 发起流程：校验模板 → 落库申请单 → 启动 Flowable → 同步首个节点待办 */
        START("发起流程", StartInstanceProcessor.class, false),
        /** 撤销申请：仅发起人本人、审批中的实例可撤销，终止引擎实例并取消全部待办 */
        CANCEL("撤销申请", CancelInstanceProcessor.class, true),
        ;

        private final String desc;
        private final Class<? extends InstanceProcessor> processor;
        /** 入口是否按 id 预加载实例：发起时尚无实例 */
        private final boolean loadInstance;
    }

    /**
     * 动作统一返回：成功标识 + 提示 + 动作结果。
     * <p>
     * 各动作的返回模型（StartDTO / CancelDTO）差异较大，统一放 {@link #data}；
     * 既有 HTTP 端点通过 {@link #data(Class)} 取回强类型结果，新增动作不需要改返回模型。
     */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final Boolean success;
        private final String msg;
        /** 动作结果（各动作自己的 DTO） */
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
