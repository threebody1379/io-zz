package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import io.zz.flow.api.FlowInstanceApi;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.producer.EventProducer;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketCommunication;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.event.inner.TicketEventCode;
import io.zz.ticket.ticket.service.BeanConverter;
import io.zz.ticket.ticket.service.TicketCommunicationService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工单统一写入口单测：主档新增时关联的 SLA / 沟通记录一起落库，ticketId 由服务回填。
 */
@ExtendWith(MockitoExtension.class)
class TicketServiceImplTest {

    @Mock
    private TicketMapper baseMapper;
    @Mock
    private BeanConverter beanConverter;
    @Mock
    private TicketSlaService ticketSlaService;
    @Mock
    private FlowInstanceApi flowInstanceApi;
    @Mock
    private ApplicationContext applicationContext;
    @Mock
    private EventProducer eventProducer;
    @Mock
    private TicketCommunicationService ticketCommunicationService;
    @InjectMocks
    private TicketServiceImpl service;

    private final WebOperator operator = WebOperator.builder()
            .operatorId(7L).operatorName("张三").build();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "baseMapper", baseMapper);
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), Ticket.class);
    }

    @Test
    void shouldWriteTicketSlaAndCommunicationsTogether() {
        when(baseMapper.insert(any(Ticket.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Ticket.class).setId(100L);
            return 1;
        });
        when(baseMapper.selectList(any())).thenReturn(
                List.of(Ticket.builder().id(100L).title("报障").build()));
        when(beanConverter.fromTicket(any(Ticket.class))).thenAnswer(invocation -> {
            Ticket source = invocation.getArgument(0);
            return TicketService.TicketDTO.builder().id(source.getId()).title(source.getTitle()).build();
        });

        TicketSla sla = TicketSla.builder().level(TicketSla.Level.NORMAL).build();
        TicketCommunication communication = TicketCommunication.builder().content("已电话联系客户").build();
        TicketService.UpsertDTO result = service.upsert(TicketService.UpsertReq.builder()
                .ticket(Ticket.builder().title("报障").build())
                .sla(sla)
                .communications(List.of(communication))
                .operator(operator)
                .build());

        assertTrue(result.isChanged());
        assertEquals(100L, result.getTicket().getId());
        assertEquals(100L, sla.getTicketId());
        assertEquals(100L, communication.getTicketId());
        verify(ticketSlaService).upsert(argThat(
                req -> req.getSla() == sla && req.getOperator() == operator));
        verify(ticketCommunicationService).upsert(argThat(
                req -> req.getCommunication() == communication));
        verify(eventProducer).send(eq(TicketEventCode.TICKET_UPSERTED), any());
    }
}
