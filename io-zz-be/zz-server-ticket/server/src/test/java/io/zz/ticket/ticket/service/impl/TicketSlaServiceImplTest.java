package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.support.common.web.WebOperator;
import io.zz.ticket.ticket.dao.TicketSlaMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.service.TicketSlaConfigService;
import io.zz.ticket.ticket.service.TicketSlaService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * SLA 统一写入口单测：新建 / 局部更新都经 upsert，计时动作在写库前生效且补操作人。
 */
@ExtendWith(MockitoExtension.class)
class TicketSlaServiceImplTest {

    @Mock
    private TicketSlaMapper baseMapper;
    @Mock
    private TicketSlaConfigService ticketSlaConfigService;
    @InjectMocks
    private TicketSlaServiceImpl service;

    private final WebOperator operator = WebOperator.builder()
            .operatorId(3L).operatorName("张三").build();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "baseMapper", baseMapper);
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), TicketSla.class);
    }

    @Test
    void shouldBuildListQueryForSingleAndBatchTicketIds() {
        QueryWrapper<TicketSla> single = TicketSlaService.ListReq.builder()
                .ticketId(10L).limitSize(1).build().toQueryWrapper();
        assertTrue(single.getSqlSegment().contains("ticket_id"));

        QueryWrapper<TicketSla> batch = TicketSlaService.ListReq.builder()
                .ticketIds(Set.of(10L, 11L)).limitSize(2).build().toQueryWrapper();
        assertTrue(batch.getSqlSegment().toUpperCase().contains("IN"));
    }

    @Test
    void shouldApplyActionAndFillAuditOnCreate() {
        TicketSla sla = TicketSla.builder().ticketId(10L).level(TicketSla.Level.NORMAL).build();
        when(baseMapper.insert(any(TicketSla.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, TicketSla.class).setId(1L);
            return 1;
        });
        when(baseMapper.selectById(1L)).thenReturn(sla);

        TicketSlaService.UpsertDTO result = service.upsert(TicketSlaService.UpsertReq.builder()
                .sla(sla)
                .operator(operator)
                .actions(List.of(TicketSlaService.Action.RESPOND))
                .build());

        assertTrue(result.isChanged());
        assertNotNull(result.getSla().getRespondTime());
        assertEquals("张三", sla.getCreator());
        assertEquals(3L, sla.getModifierId());
    }

    @Test
    void shouldApplyResumeActionOnUpdate() {
        LocalDateTime now = LocalDateTime.now();
        TicketSla sla = TicketSla.builder()
                .id(2L)
                .ticketId(10L)
                .pausedAt(now.minusMinutes(10))
                .pausedMillis(0L)
                .respondDeadline(now.plusMinutes(10))
                .resolveDeadline(now.plusMinutes(20))
                .build();
        when(baseMapper.updateById(any(TicketSla.class))).thenReturn(1);
        when(baseMapper.selectById(2L)).thenReturn(sla);

        TicketSlaService.UpsertDTO result = service.upsert(TicketSlaService.UpsertReq.builder()
                .sla(sla)
                .operator(operator)
                .actions(List.of(TicketSlaService.Action.RESUME))
                .build());

        assertTrue(result.isChanged());
        assertNull(sla.getPausedAt());
        assertTrue(sla.getPausedMillis() > 0);
        assertTrue(sla.getRespondDeadline().isAfter(now.plusMinutes(10)));
        assertEquals("张三", sla.getModifier());
    }

    @Test
    void shouldNotEvaluateWhilePaused() {
        Ticket ticket = Ticket.builder()
                .id(10L)
                .code("T-2026-001")
                .status(Ticket.Status.APPROVING)
                .build();
        LocalDateTime now = LocalDateTime.now();
        TicketSla sla = TicketSla.builder()
                .ticketId(10L)
                .level(TicketSla.Level.NORMAL)
                .responseMinutes(60)
                .resolveMinutes(240)
                .respondDeadline(now.minusMinutes(1))
                .resolveDeadline(now.plusMinutes(30))
                .pausedAt(now.minusMinutes(5))
                .pausedMillis(0L)
                .build();

        assertNull(service.evaluate(ticket, sla));
    }
}
