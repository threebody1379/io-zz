package io.zz.uc.org.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.uc.org.dao.OrgMapper;
import io.zz.uc.org.entity.Org;
import io.zz.uc.org.service.OrgBeanConverter;
import io.zz.uc.org.service.OrgService;
import io.zz.uc.user.dao.UserMapper;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.service.UserBeanConverter;
import io.zz.uc.user.service.UserService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * {@link OrgServiceImpl} 用例：needLeader 回填部门主管
 */
@ExtendWith(MockitoExtension.class)
class OrgServiceImplTest {

    @Mock
    private EventProducer eventProducer;

    @Mock
    private OrgBeanConverter orgBeanConverter;

    @Mock
    private UserBeanConverter userBeanConverter;

    @Mock
    private UserMapper userMapper;

    @Mock
    private OrgMapper orgMapper;

    @InjectMocks
    private OrgServiceImpl orgService;

    /**
     * lambda 条件构造依赖实体 TableInfo 缓存，纯单测环境需手动初始化
     */
    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Org.class);
        TableInfoHelper.initTableInfo(assistant, User.class);
    }

    @BeforeEach
    void setUp() {
        // list() 走 ServiceImpl.baseMapper，单测中显式注入
        ReflectionTestUtils.setField(orgService, "baseMapper", orgMapper);
    }

    /**
     * needLeader=true：查询结果按 leader_id 回填部门主管信息
     */
    @Test
    void list_needLeader_shouldFillLeader() {
        Org org = org(3L, 2L, 9001L);
        OrgService.OrgDTO dto = new OrgService.OrgDTO();
        dto.setId(3L);
        dto.setLeaderId(9001L);
        when(orgMapper.selectList(any())).thenReturn(List.of(org));
        when(orgBeanConverter.fromOrg(any())).thenReturn(dto);
        User leader = new User();
        leader.setId(9001L);
        leader.setUsername("zhangsan");
        leader.setNickName("张三");
        when(userMapper.selectList(any())).thenReturn(List.of(leader));
        UserService.UserDTO leaderDTO = new UserService.UserDTO();
        leaderDTO.setId(9001L);
        leaderDTO.setUsername("zhangsan");
        leaderDTO.setNickName("张三");
        when(userBeanConverter.fromUser(any(), any())).thenReturn(leaderDTO);

        List<OrgService.OrgDTO> records = orgService.list(
                OrgService.ListReq.builder().needLeader(true).build());

        assertEquals(1, records.size());
        assertNotNull(records.getFirst().getLeader());
        assertEquals(9001L, records.getFirst().getLeader().getId());
        assertEquals("张三", records.getFirst().getLeader().getNickName());
    }

    private static Org org(Long id, Long parentId, Long leaderId) {
        Org org = new Org();
        org.setId(id);
        org.setParentId(parentId);
        org.setLeaderId(leaderId);
        return org;
    }
}
