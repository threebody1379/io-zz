package io.zz.flow.instance.runtime;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.flow.instance.dao.InstanceCcMapper;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceCc;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 抄送同步器单测：按「已流经的抄送节点 + 合法抄送人」幂等落库。
 */
class InstanceCcSynchronizerTest {

    @BeforeAll
    static void initTableInfo() {
        // lambda 条件需要实体元数据（列名映射）缓存，脱离 Spring 容器时手动初始化
        MybatisConfiguration configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, "test"), InstanceCc.class);
    }

    @Test
    void shouldInsertOnlyReachedNodesAndSkipRecordedUsers() {
        InstanceCcMapper mapper = mock(InstanceCcMapper.class);
        // 已落库：节点 n_cc1 的抄送人 2001
        when(mapper.selectList(any())).thenReturn(List.of(
                InstanceCc.builder().nodeId("n_cc1").ccUserId(2001L).build()));

        ProcessRuntimeGateway gateway = gateway(
                List.of(
                        new ProcessRuntimeGateway.CcNode("n_cc1", "抄送财务", "2001, 2002,abc,2001"),
                        new ProcessRuntimeGateway.CcNode("n_cc2", "抄送法务", "3001")),
                Set.of("n_cc1", "startEvent1"));

        Instance instance = Instance.builder()
                .id(9L)
                .flowableDefId("p_demo:1:1")
                .flowableProcessInstanceId("pid-1")
                .build();

        new InstanceCcSynchronizer(gateway, mapper).syncCcRecords(instance, null);

        ArgumentCaptor<InstanceCc> captor = ArgumentCaptor.forClass(InstanceCc.class);
        verify(mapper).insert(captor.capture());
        InstanceCc inserted = captor.getValue();
        // n_cc2 未流经不抄送；2001 已存在、abc 非数字均跳过，只剩 2002
        assertEquals("n_cc1", inserted.getNodeId());
        assertEquals("抄送财务", inserted.getNodeName());
        assertEquals(2002L, inserted.getCcUserId());
        assertEquals(9L, inserted.getInstanceId());
        // 无操作人时回退系统操作人，避免 creator_id 非空约束报错
        assertEquals(0L, inserted.getCreatorId());
        assertEquals("系统", inserted.getCreator());
    }

    @Test
    void shouldSkipWhenNoCcNodeReached() {
        InstanceCcMapper mapper = mock(InstanceCcMapper.class);
        ProcessRuntimeGateway gateway = gateway(
                List.of(new ProcessRuntimeGateway.CcNode("n_cc1", "抄送财务", "2001")),
                Set.of("startEvent1"));

        Instance instance = Instance.builder()
                .id(9L)
                .flowableDefId("p_demo:1:1")
                .flowableProcessInstanceId("pid-1")
                .build();

        new InstanceCcSynchronizer(gateway, mapper).syncCcRecords(instance, null);

        verify(mapper, never()).insert(any(InstanceCc.class));
        verify(mapper, never()).selectList(any());
    }

    @Test
    void shouldDoNothingWithoutProcessInstanceId() {
        InstanceCcMapper mapper = mock(InstanceCcMapper.class);
        ProcessRuntimeGateway gateway = gateway(
                List.of(new ProcessRuntimeGateway.CcNode("n_cc1", "抄送财务", "2001")),
                Set.of("n_cc1"));

        new InstanceCcSynchronizer(gateway, mapper).syncCcRecords(
                Instance.builder().id(9L).flowableDefId("p_demo:1:1").build(), null);

        verify(mapper, never()).insert(any(InstanceCc.class));
        verify(mapper, never()).selectList(any());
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
