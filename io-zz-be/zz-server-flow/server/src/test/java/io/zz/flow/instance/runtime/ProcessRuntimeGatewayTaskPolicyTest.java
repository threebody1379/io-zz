package io.zz.flow.instance.runtime;

import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.common.engine.impl.util.io.StringStreamSource;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 审批策略解析单测：compiler 把会签 / 无人处理 / 同人处理 / 限时写成 userTask 的
 * {@code flowable:field name="approvalPolicy"}（JSON），需确认引擎解析后能按节点读回并按默认值兜底。
 */
class ProcessRuntimeGatewayTaskPolicyTest {

    /** 与 simple/compiler.ts 生成的结构一致（userTask + extensionElements/flowable:field） */
    private static final String BPMN = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         xmlns:flowable="http://flowable.org/bpmn"
                         targetNamespace="http://www.flowable.org/processdef">
              <process id="p_policy" name="策略流程" isExecutable="true">
                <startEvent id="startEvent1" flowable:initiator="initiator" />
                <userTask id="n_policy" name="会签审批" flowable:candidateUsers="1,2,3">
                  <extensionElements>
                    <flowable:field name="approvalPolicy"
                                    stringValue="{&quot;taskMode&quot;:{&quot;type&quot;:&quot;AND&quot;},&quot;needSign&quot;:true,&quot;noUserHandler&quot;:{&quot;assigned&quot;:&quot;9&quot;,&quot;type&quot;:&quot;TO_USER&quot;},&quot;sameRoot&quot;:{&quot;type&quot;:&quot;TO_SKIP&quot;},&quot;timeout&quot;:{&quot;enable&quot;:true,&quot;time&quot;:2,&quot;timeUnit&quot;:&quot;H&quot;,&quot;type&quot;:&quot;TO_REFUSE&quot;}}" />
                  </extensionElements>
                </userTask>
                <userTask id="n_plain" name="审批人" flowable:assignee="1" />
                <endEvent id="endEvent1" />
              </process>
            </definitions>
            """;

    private static BpmnModel model() {
        return new BpmnXMLConverter().convertToBpmnModel(new StringStreamSource(BPMN), false, false);
    }

    @Test
    void shouldReadApprovalPolicyFromUserTaskExtensionElement() {
        ProcessRuntimeGateway.TaskPolicy policy =
                ProcessRuntimeGateway.taskPolicyOf(model().getFlowElement("n_policy"));

        assertEquals(ProcessRuntimeGateway.TaskPolicy.AND, policy.taskMode());
        assertTrue(policy.multiApprove());
        assertTrue(policy.needSign());
        // 会签为全部同意：3 个审批人需 3 人同意
        assertEquals(3, policy.threshold(3));

        assertEquals(ProcessRuntimeGateway.TaskPolicy.TO_USER, policy.noUserType());
        assertEquals("9", policy.noUserAssigned());
        assertEquals(ProcessRuntimeGateway.TaskPolicy.TO_SKIP, policy.sameRootType());

        ProcessRuntimeGateway.TaskPolicy.Timeout timeout = policy.effectiveTimeout();
        assertEquals("H", timeout.getTimeUnit());
        assertEquals(ProcessRuntimeGateway.TaskPolicy.TO_REFUSE, timeout.getType());
    }

    @Test
    void shouldFallbackToDefaultsWhenPolicyAbsent() {
        ProcessRuntimeGateway.TaskPolicy policy =
                ProcessRuntimeGateway.taskPolicyOf(model().getFlowElement("n_plain"));

        // 未配置策略：或签 / 无需签字 / 审批人为空自动通过 / 本人审批 / 不限时
        assertEquals(ProcessRuntimeGateway.TaskPolicy.OR, policy.taskMode());
        assertFalse(policy.multiApprove());
        assertFalse(policy.needSign());
        assertEquals(1, policy.threshold(3));
        assertEquals(ProcessRuntimeGateway.TaskPolicy.TO_NEXT, policy.noUserType());
        assertEquals(ProcessRuntimeGateway.TaskPolicy.TO_SELF, policy.sameRootType());
        assertNull(policy.effectiveTimeout());

        // 节点不存在时同样按默认策略
        assertEquals(ProcessRuntimeGateway.TaskPolicy.OR,
                ProcessRuntimeGateway.taskPolicyOf(null).taskMode());
    }

    @Test
    void shouldComputeTimeoutDeadline() {
        ProcessRuntimeGateway.TaskPolicy.Timeout timeout = new ProcessRuntimeGateway.TaskPolicy.Timeout();
        timeout.setEnable(true);
        timeout.setTime(2);

        LocalDateTime start = LocalDateTime.of(2026, 5, 1, 9, 0);

        timeout.setTimeUnit("H");
        assertEquals(LocalDateTime.of(2026, 5, 1, 11, 0), timeout.deadlineOf(start));

        timeout.setTimeUnit("D");
        assertEquals(LocalDateTime.of(2026, 5, 3, 9, 0), timeout.deadlineOf(start));

        // 未配置单位按分钟，数值非法按 1
        timeout.setTimeUnit(null);
        assertEquals(LocalDateTime.of(2026, 5, 1, 9, 2), timeout.deadlineOf(start));
        timeout.setTime(0);
        assertEquals(LocalDateTime.of(2026, 5, 1, 9, 1), timeout.deadlineOf(start));

        // 缺少起算时间无法判断
        assertNull(timeout.deadlineOf(null));
    }

    @Test
    void shouldFallbackToDefaultsWhenPolicyMalformed() {
        BpmnModel model = new BpmnXMLConverter().convertToBpmnModel(new StringStreamSource("""
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://www.flowable.org/processdef">
                  <process id="p_bad" name="坏配置" isExecutable="true">
                    <startEvent id="startEvent1" />
                    <userTask id="n_bad" name="审批人" flowable:assignee="1">
                      <extensionElements>
                        <flowable:field name="approvalPolicy" stringValue="not-a-json" />
                      </extensionElements>
                    </userTask>
                  </process>
                </definitions>
                """), false, false);

        // 坏 JSON 不能阻断流程，按默认策略执行
        ProcessRuntimeGateway.TaskPolicy policy =
                ProcessRuntimeGateway.taskPolicyOf(model.getFlowElement("n_bad"));
        assertEquals(ProcessRuntimeGateway.TaskPolicy.OR, policy.taskMode());
        assertEquals(ProcessRuntimeGateway.TaskPolicy.TO_NEXT, policy.noUserType());
    }
}
