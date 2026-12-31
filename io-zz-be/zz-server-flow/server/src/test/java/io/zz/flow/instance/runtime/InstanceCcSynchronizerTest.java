package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.flow.instance.dao.InstanceCcMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceCc;
import io.zz.flow.instance.service.InstanceCcService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 抄送同步器单测：按「已流经的抄送节点 + 合法抄送人」幂等走 service 写入。
 */
class InstanceCcSynchronizerTest {

    private InstanceCcService instanceCcService;

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, "test"), InstanceCc.class);
    }

    @BeforeEach
    void setUp() {
        instanceCcService = mock(InstanceCcService.class);
        when(instanceCcService.upsert(any(InstanceCcService.UpsertReq.class)))
                .thenReturn(InstanceCcService.UpsertDTO.builder().changed(true).build());
    }

    @Test
    void shouldInsertOnlyReachedNodesAndSkipRecordedUsers() {
        InstanceCcMapper mapper = mock(InstanceCcMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(
                InstanceCc.builder().nodeId("n_cc1").ccPersonId(2001L).build()));

        ProcessRuntimeGateway gateway = gateway(
                List.of(
                        new ProcessRuntimeGateway.CcNode("n_cc1", "抄送财务", "2001, 2002,abc,2001"),
                        new ProcessRuntimeGateway.CcNode("n_cc2", "抄送法务", "3001")),
                Set.of("n_cc1", "startEvent1"));

        new InstanceCcSynchronizer(gateway, mapper, instanceCcService)
                .syncCcRecords(instance(), null);

        ArgumentCaptor<InstanceCcService.UpsertReq> captor =
                ArgumentCaptor.forClass(InstanceCcService.UpsertReq.class);
        verify(instanceCcService).upsert(captor.capture());
        InstanceCc inserted = captor.getValue().getCc();
        // n_cc2 未流经不抄送；2001 已存在、abc 非数字均跳过，只剩 2002
        assertEquals("n_cc1", inserted.getNodeId());
        assertEquals("抄送财务", inserted.getNodeName());
        assertEquals(2002L, inserted.getCcPersonId());
        assertEquals(9L, inserted.getInstanceId());
        // 操作人由 service 统一补齐，同步器不再手填 creator / modifier
        assertNull(inserted.getCreatorId());
    }

    @Test
    void shouldSkipWhenNoCcNodeReached() {
        InstanceCcMapper mapper = mock(InstanceCcMapper.class);
        ProcessRuntimeGateway gateway = gateway(
                List.of(new ProcessRuntimeGateway.CcNode("n_cc1", "抄送财务", "2001")),
                Set.of("startEvent1"));

        new InstanceCcSynchronizer(gateway, mapper, instanceCcService)
                .syncCcRecords(instance(), null);

        verify(instanceCcService, never()).upsert(any(InstanceCcService.UpsertReq.class));
        verify(mapper, never()).selectList(any());
    }

    @Test
    void shouldDoNothingWithoutProcessInstanceId() {
        InstanceCcMapper mapper = mock(InstanceCcMapper.class);
        ProcessRuntimeGateway gateway = gateway(
                List.of(new ProcessRuntimeGateway.CcNode("n_cc1", "抄送财务", "2001")),
                Set.of("n_cc1"));

        new InstanceCcSynchronizer(gateway, mapper, instanceCcService).syncCcRecords(
                Instance.builder().id(9L).flowableDefId("p_demo:1:1").build(), null);

        verify(instanceCcService, never()).upsert(any(InstanceCcService.UpsertReq.class));
        verify(mapper, never()).selectList(any());
    }

    private static Instance instance() {
        return Instance.builder()
                .id(9L)
                .flowableDefId("p_demo:1:1")
                .flowableProcessInstanceId("pid-1")
                .build();
    }

    /** 用匿名子类固定抄送节点与已流经活动，避免依赖真实 Flowable 引擎 */
    private ProcessRuntimeGateway gateway(List<ProcessRuntimeGateway.CcNode> nodes, Set<String> finished) {
        return new ProcessRuntimeGateway(null, null, null, null, null) {
            @Override
            public List<CcNode> ccNodes(String processDefinitionId) {
                return nodes;
            }

            @Override
            public Set<String> finishedActivityIds(String processInstanceId) {
                return finished;
            }
        };
    }
}
