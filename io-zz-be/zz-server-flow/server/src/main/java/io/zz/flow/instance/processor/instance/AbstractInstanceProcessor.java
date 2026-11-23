package io.zz.flow.instance.processor.instance;

import io.zz.flow.instance.runtime.InstanceTaskSynchronizer;
import io.zz.flow.instance.runtime.PersonResolver;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.web.WebOperator;

/**
 * 流程实例动作处理器基类：统一操作人校验、引擎/待办同步依赖与动作结果回查。
 * <p>
 * 子类只写自己的动作逻辑；这里<b>不写实例状态</b>——终态回填、表单回写、待办/抄送同步一律走
 * {@link InstanceService} 的内部编排方法，保证操作人、时间与幂等口径一致。
 */
public abstract class AbstractInstanceProcessor implements InstanceProcessor {

    protected final InstanceService instanceService;
    protected final ProcessRuntimeGateway runtimeGateway;
    protected final InstanceTaskSynchronizer taskSynchronizer;
    protected final PersonResolver personResolver;

    protected AbstractInstanceProcessor(InstanceService instanceService,
                                        ProcessRuntimeGateway runtimeGateway,
                                        InstanceTaskSynchronizer taskSynchronizer,
                                        PersonResolver personResolver) {
        this.instanceService = instanceService;
        this.runtimeGateway = runtimeGateway;
        this.taskSynchronizer = taskSynchronizer;
        this.personResolver = personResolver;
    }

    /** 写操作必须能定位到当前人员：动作自己给出业务化的提示语。 */
    protected Long requirePersonId(WebOperator operator, String msg) {
        return personResolver.requirePersonId(operator, msg);
    }

    /** 动作结束统一回查最新实例，避免手工拼接返回对象（状态 / 修改人由 DB 决定）。 */
    protected InstanceService.InstanceDTO reload(Long instanceId) {
        return instanceService.list(InstanceService.ListReq.builder()
                        .id(instanceId)
                        .limitSize(1)
                        .build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }
}
