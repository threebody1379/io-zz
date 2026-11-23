package io.zz.flow.instance.processor;

import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.processor.instance.InstanceProcessor;
import io.zz.flow.instance.processor.instance.impl.StartInstanceProcessor;
import io.zz.flow.instance.processor.task.InstanceTaskProcessor;
import io.zz.flow.instance.processor.task.impl.AddSignTaskProcessor;
import io.zz.flow.instance.processor.task.impl.ApproveTaskProcessor;
import io.zz.flow.instance.service.InstanceService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 动作分发契约单测：请求体 → 处理器私有 Param 的解析、ProcessResult 强类型取值、Action 与处理器类型匹配。
 */
class ProcessorContractTest {

    @Test
    void shouldParseApproveParams() {
        InstanceTaskProcessor.ProcessContext context = InstanceTaskProcessor.ProcessContext.builder()
                .action(InstanceTaskProcessor.Action.APPROVE)
                .params(Map.of("action", "APPROVED", "comment", "同意",
                        "formData", Map.of("amount", 100)))
                .build();

        ApproveTaskProcessor.Param param = context.params(ApproveTaskProcessor.Param.class);

        assertEquals(InstanceTask.Action.APPROVED, param.getAction());
        assertEquals("同意", param.getComment());
        assertEquals(100, ((Number) param.getFormData().get("amount")).intValue());
    }

    @Test
    void shouldParseAddSignParams() {
        InstanceTaskProcessor.ProcessContext context = InstanceTaskProcessor.ProcessContext.builder()
                .action(InstanceTaskProcessor.Action.ADD_SIGN)
                .params(Map.of("personIds", List.of(1, 2), "type", "BEFORE", "comment", "请加签"))
                .build();

        AddSignTaskProcessor.Param param = context.params(AddSignTaskProcessor.Param.class);

        assertEquals(InstanceTask.SignType.BEFORE, param.getType());
        assertEquals(List.of(1L, 2L), param.getPersonIds());
        assertEquals("请加签", param.getComment());
    }

    @Test
    void shouldParseStartParams() {
        InstanceProcessor.ProcessContext context = InstanceProcessor.ProcessContext.builder()
                .action(InstanceProcessor.Action.START)
                .params(Map.of("templateId", 9, "title", "请假", "formData", Map.of("days", 3)))
                .build();

        StartInstanceProcessor.Param param = context.params(StartInstanceProcessor.Param.class);

        assertEquals(Long.valueOf(9L), param.getTemplateId());
        assertEquals("请假", param.getTitle());
        assertEquals(3, ((Number) param.getFormData().get("days")).intValue());
    }

    @Test
    void shouldReturnTypedResult() {
        InstanceService.StartDTO dto = InstanceService.StartDTO.builder().build();

        InstanceProcessor.ProcessResult result = InstanceProcessor.ProcessResult.success(dto);

        assertSame(dto, result.data(InstanceService.StartDTO.class));
    }

    @Test
    void everyActionShouldPointToMatchingProcessorType() {
        for (InstanceProcessor.Action action : InstanceProcessor.Action.values()) {
            assertTrue(InstanceProcessor.class.isAssignableFrom(action.getProcessor()),
                    "实例动作未指向 InstanceProcessor 实现: " + action);
        }
        for (InstanceTaskProcessor.Action action : InstanceTaskProcessor.Action.values()) {
            assertTrue(InstanceTaskProcessor.class.isAssignableFrom(action.getProcessor()),
                    "任务动作未指向 InstanceTaskProcessor 实现: " + action);
        }
    }
}
