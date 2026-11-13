package io.zz.flow.instance.runtime;

import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.common.engine.impl.util.io.StringStreamSource;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 办理人字段权限解析单测：compiler 生成的 {@code flowable:field} 挂在 userTask 的通用扩展元素上，
 * 需确认引擎解析后能按节点读回权限 JSON。
 */
class ProcessRuntimeGatewayFormPermissionsTest {

    /** 与 simple/compiler.ts 生成的结构一致（userTask + extensionElements/flowable:field） */
    private static final String BPMN = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         xmlns:flowable="http://flowable.org/bpmn"
                         targetNamespace="http://www.flowable.org/processdef">
              <process id="p_demo" name="办理流程" isExecutable="true">
                <startEvent id="startEvent1" flowable:initiator="initiator" />
                <userTask id="n_handler" name="办理人" flowable:assignee="1">
                  <extensionElements>
                    <flowable:field name="formPermissions"
                                    stringValue="{&quot;amount&quot;:&quot;EDIT&quot;,&quot;remark&quot;:&quot;REQUIRED&quot;}" />
                  </extensionElements>
                </userTask>
                <userTask id="n_plain" name="审批人" flowable:assignee="2" />
                <endEvent id="endEvent1" />
              </process>
            </definitions>
            """;

    @Test
    void shouldReadFormPermissionsFromUserTaskExtensionElement() {
        BpmnModel model = new BpmnXMLConverter()
                .convertToBpmnModel(new StringStreamSource(BPMN), false, false);

        assertEquals(Map.of("amount", "EDIT", "remark", "REQUIRED"),
                ProcessRuntimeGateway.formPermissionsOf(model.getFlowElement("n_handler")));
        // 未配置字段权限的节点、不存在的节点均返回空
        assertTrue(ProcessRuntimeGateway.formPermissionsOf(model.getFlowElement("n_plain")).isEmpty());
        assertTrue(ProcessRuntimeGateway.formPermissionsOf(null).isEmpty());
    }
}
