package io.zz.flow.instance.runtime;

import io.zz.flow.instance.dao.InstanceMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.service.InstanceService;
import io.zz.support.common.cloud.vo.JobLogVO;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.redis.job.JobResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 定时补偿任务的租户轮转：定时任务无登录上下文，必须逐租户切换上下文后处理。
 */
class InstanceRuntimeSyncJobTest {

    @AfterEach
    void clearContext() {
        DataIsolationContext.clear();
    }

    @Test
    void shouldSyncEachTenantWithIsolatedContext() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(1L), tenantRow(2L)));
        // 查询可用的租户上下文必须与实例租户一致，否则多租户下读写会串租户
        when(instanceService.list(any(InstanceService.ListReq.class))).thenAnswer(invocation -> {
            Long tenantId = DataIsolationContext.getTenant().getTenantId();
            InstanceService.InstanceDTO dto = new InstanceService.InstanceDTO();
            dto.setId(tenantId * 10);
            dto.setTenantId(tenantId);
            dto.setFlowableProcessInstanceId("p" + tenantId);
            return List.of(dto);
        });
        when(executor.sync(any(Instance.class))).thenAnswer(invocation -> {
            Instance instance = invocation.getArgument(0);
            assertEquals(instance.getTenantId(), DataIsolationContext.getTenant().getTenantId());
            return false;
        });

        JobResult result = new InstanceRuntimeSyncJob(instanceService, instanceMapper, executor, new FlowRuntimeMetrics())
                .syncRunningInstances();

        verify(executor, times(2)).sync(any(Instance.class));
        assertEquals(JobLogVO.Status.SUCCESS, result.getStatus());
        assertEquals(2, ((Number) result.getResults().get("scanned")).intValue());
        // 处理完必须清理上下文，避免残留租户影响后续任务
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldDoNothingWithoutRunningInstance() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of());

        JobResult result = new InstanceRuntimeSyncJob(instanceService, instanceMapper, executor, new FlowRuntimeMetrics())
                .syncRunningInstances();

        verify(executor, times(0)).sync(any());
        assertEquals(0, ((Number) result.getResults().get("scanned")).intValue());
        assertNull(DataIsolationContext.getTenant());
    }

    @Test
    void shouldResetCursorWhenTenantBatchIsEmpty() {
        InstanceService instanceService = mock(InstanceService.class);
        InstanceMapper instanceMapper = mock(InstanceMapper.class);
        RuntimeSyncExecutor executor = mock(RuntimeSyncExecutor.class);
        when(instanceMapper.selectList(any())).thenReturn(List.of(tenantRow(7L)));
        when(instanceService.list(any(InstanceService.ListReq.class))).thenReturn(List.of());

        InstanceRuntimeSyncJob job = new InstanceRuntimeSyncJob(instanceService, instanceMapper, executor, new FlowRuntimeMetrics());
        job.syncRunningInstances();
        job.syncRunningInstances();

        // 空批次时游标归零，第二轮仍从 id > 0 开始扫描
        verify(instanceService, times(2)).list(any(InstanceService.ListReq.class));
        verify(executor, times(0)).sync(any());
    }

    /** 跨租户定位查询只带回 tenant_id 的行 */
    private static Instance tenantRow(Long tenantId) {
        Instance instance = new Instance();
        instance.setTenantId(tenantId);
        return instance;
    }
}
