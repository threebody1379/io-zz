package io.zz.flow.instance.processor.task;

import io.zz.flow.instance.entity.InstanceTask;
import io.zz.flow.instance.runtime.ProcessRuntimeGateway;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.web.WebOperator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 表单回写调用点：upsert 只带 id + 合并后的完整快照，流程变量只写本次变更字段。
 */
class AbstractInstanceTaskProcessorFormDataTest {

    private final InstanceService instanceService = mock(InstanceService.class);
    private final ProcessRuntimeGateway runtimeGateway = mock(ProcessRuntimeGateway.class);

    private static class TestProcessor extends AbstractInstanceTaskProcessor {
        TestProcessor(InstanceService instanceService, ProcessRuntimeGateway runtimeGateway) {
            super(null, instanceService, null, runtimeGateway, null, null);
        }

        @Override
        public InstanceTaskProcessor.ProcessResult process(InstanceTaskProcessor.ProcessContext context) {
            return null;
        }

        void apply(InstanceTask task, InstanceService.InstanceDTO instance,
                   Map<String, Object> formData, WebOperator operator) {
            applyFormData(task, instance, formData, operator);
        }
    }

    private InstanceTask task() {
        InstanceTask task = new InstanceTask();
        task.setNodeId("n_handler");
        return task;
    }

    private InstanceService.InstanceDTO instance() {
        InstanceService.InstanceDTO instance = new InstanceService.InstanceDTO();
        instance.setId(7L);
        instance.setFlowableDefId("def:1");
        instance.setFlowableProcessInstanceId("pid-1");
        instance.setFormData(new HashMap<>(Map.of("amount", 100, "keep", "原值")));
        return instance;
    }

    @Test
    void shouldUpsertMergedSnapshotAndOnlyChangedVariables() {
        when(runtimeGateway.formPermissions("def:1", "n_handler"))
                .thenReturn(Map.of("amount", "EDIT", "reason", "REQUIRED", "secret", "HIDDEN"));
        when(instanceService.upsert(any(InstanceService.UpsertReq.class)))
                .thenReturn(InstanceService.UpsertDTO.builder()
                        .instance(new InstanceService.InstanceDTO()).build());
        WebOperator operator = WebOperator.builder().operatorId(9L).operatorName("审批人").build();

        new TestProcessor(instanceService, runtimeGateway).apply(task(), instance(),
                Map.of("amount", 200, "reason", "补填", "secret", "越权"), operator);

        ArgumentCaptor<InstanceService.UpsertReq> captor =
                ArgumentCaptor.forClass(InstanceService.UpsertReq.class);
        verify(instanceService).upsert(captor.capture());
        InstanceService.UpsertReq req = captor.getValue();
        assertEquals(Long.valueOf(7L), req.getInstance().getId());
        Map<String, Object> expected = new HashMap<>();
        expected.put("amount", 200);
        expected.put("keep", "原值");
        expected.put("reason", "补填");
        assertEquals(expected, req.getInstance().getFormData());
        // 只带 id + formData，避免 updateById 触及其它列
        assertNull(req.getInstance().getTitle());
        assertNull(req.getInstance().getStatus());
        assertSame(operator, req.getOperator());

        Map<String, Object> expectedVariables = new HashMap<>();
        expectedVariables.put("amount", 200);
        expectedVariables.put("reason", "补填");
        verify(runtimeGateway).setVariables("pid-1", expectedVariables);
    }

    @Test
    void shouldSkipUpsertWhenNoWritableChange() {
        when(runtimeGateway.formPermissions("def:1", "n_handler"))
                .thenReturn(Map.of("amount", "EDIT"));

        new TestProcessor(instanceService, runtimeGateway).apply(task(), instance(),
                Map.of("secret", "越权"), WebOperator.SYS);

        verify(instanceService, never()).upsert(any(InstanceService.UpsertReq.class));
        verify(runtimeGateway, never()).setVariables(anyString(), anyMap());
    }
}
