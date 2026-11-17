package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.api.FlowInstanceApi;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.processor.TicketProcessor;
import io.zz.ticket.ticket.service.BeanConverter;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 工单服务实现：查询、动作分发与列表 SLA 装配。
 * <p>
 * 新增/更新、审批、认领、分派等写操作全部由 {@link #process(ProcessReq)} 分发到
 * {@link TicketProcessor}，本类不再承载具体动作逻辑。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TicketServiceImpl extends ServiceImpl<TicketMapper, Ticket> implements TicketService {

    private final BeanConverter beanConverter;
    private final TicketSlaService ticketSlaService;
    private final FlowInstanceApi flowInstanceApi;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public TicketProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        TicketProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        TicketDTO ticket = action.isLoadTicket() ? requireTicket(req.getId()) : null;
        TicketProcessor processor = applicationContext.getBean(action.getProcessor());
        TicketProcessor.ProcessResult result = processor.process(TicketProcessor.ProcessContext.builder()
                .action(action)
                .ticket(ticket)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        // 处理器用异常表达失败；success=false 是保留给「业务失败但不算异常」的场景，统一转业务异常
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    @Override
    public boolean exists(Long id) {
        return id != null && count(Wrappers.<Ticket>lambdaQuery().eq(Ticket::getId, id)) > 0;
    }

    /** 按 ID 预加载工单（动作入口统一加载，避免各 processor 重复查库）。 */
    private TicketDTO requireTicket(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "工单ID不能为空");
        return list(ListReq.builder().id(id).limitSize(1).build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("工单不存在"));
    }

    @Override
    public FlowInstanceApi.InstanceResult flowProgress(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "工单ID不能为空");
        TicketDTO ticket = list(ListReq.builder().id(id).build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        if (ticket.getFlowInstanceId() == null) {
            return null;
        }
        return flowInstanceApi.detail(FlowInstanceApi.DetailReq.builder()
                .id(ticket.getFlowInstanceId())
                .needTasks(true)
                .build());
    }

    @Override
    public IPage<TicketDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Ticket> wrapper = req.toQueryWrapper();
        IPage<Ticket> page = page(PageConverter.toMybatis(req, Ticket.class), wrapper);

        IPage<TicketDTO> res = page.convert(beanConverter::fromTicket);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<TicketDTO> list(ListReq req) {
        QueryWrapper<Ticket> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<TicketDTO> list = list(wrapper).stream()
                .map(beanConverter::fromTicket)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库：
     * SLA 档案（ticket_sla）按 ticket_id 一次批量回填到 DTO。
     */
    private void assemble(List<TicketDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Long> ticketIds = records.stream().map(Ticket::getId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, TicketSla> slaMap = ticketSlaService.list(TicketSlaService.ListReq.builder()
                        .ticketIds(Set.copyOf(ticketIds))
                        .limitSize(ticketIds.size())
                        .build()).stream()
                .collect(Collectors.toMap(TicketSla::getTicketId, sla -> sla, (left, right) -> left));
        records.forEach(record -> record.setSla(slaMap.get(record.getId())));
    }
}
