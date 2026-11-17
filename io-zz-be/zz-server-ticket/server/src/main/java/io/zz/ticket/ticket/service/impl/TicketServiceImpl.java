package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.api.FlowInstanceApi;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketCommunication;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.event.inner.TicketEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketStatusChangedPayload;
import io.zz.ticket.ticket.event.inner.payload.TicketUpsertedPayload;
import io.zz.ticket.ticket.processor.TicketProcessor;
import io.zz.ticket.ticket.service.BeanConverter;
import io.zz.ticket.ticket.service.TicketCommunicationService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Lazy;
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
 * 工单服务实现：查询、动作分发、工单及其关联数据的统一写入与列表 SLA 装配。
 * <p>
 * 工单主档 / 沟通记录 / SLA 档案的全部落库收敛在 {@link #upsert(UpsertReq)}；
 * 审批、认领、分派等动作由 {@link #process(ProcessReq)} 分发到 processor，processor 只做
 * 业务编排与校验，写库一律回调 {@link #upsert(UpsertReq)}。
 */
@Slf4j
@Service
public class TicketServiceImpl extends ServiceImpl<TicketMapper, Ticket> implements TicketService {

    private final BeanConverter beanConverter;
    private final TicketSlaService ticketSlaService;
    private final FlowInstanceApi flowInstanceApi;
    private final ApplicationContext applicationContext;
    private final EventProducer eventProducer;
    /** 沟通记录服务反向依赖本服务的 exists()，用 @Lazy 打破构造期循环依赖 */
    private final TicketCommunicationService ticketCommunicationService;

    /**
     * 显式构造器：{@link TicketCommunicationService} 标 {@link Lazy}，
     * 打破 {@code TicketServiceImpl → TicketCommunicationServiceImpl → TicketServiceImpl} 循环。
     */
    public TicketServiceImpl(BeanConverter beanConverter,
                             TicketSlaService ticketSlaService,
                             FlowInstanceApi flowInstanceApi,
                             ApplicationContext applicationContext,
                             EventProducer eventProducer,
                             @Lazy TicketCommunicationService ticketCommunicationService) {
        this.beanConverter = beanConverter;
        this.ticketSlaService = ticketSlaService;
        this.flowInstanceApi = flowInstanceApi;
        this.applicationContext = applicationContext;
        this.eventProducer = eventProducer;
        this.ticketCommunicationService = ticketCommunicationService;
    }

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

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Zssert.checkNonNull(req, "更新请求不能为空");
        Ticket ticket = req.getTicket();
        Zssert.checkNonNull(ticket, "工单不能为空");
        WebOperator operator = req.getOperator();
        Zssert.checkNonNull(operator, "操作人不能为空");
        Zssert.checkNonNull(operator.getOperatorId(), "操作人不能为空");

        // 旧值：特性位叠加与事件 oldValue 都用这份（含 SLA 档案）
        TicketDTO exist = ticket.getId() == null ? null : requireTicket(ticket.getId());
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            long feature = Optional.ofNullable(exist).map(Ticket::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature,
                    Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()));
            feature = BitMask.disableBits(feature,
                    Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()));
            ticket.setFeature(feature);
        }

        boolean isChanged;
        if (ticket.getId() == null) {
            ticket.setCreator(operator.getOperatorName());
            ticket.setCreatorId(operator.getOperatorId());
            ticket.setModifier(operator.getOperatorName());
            ticket.setModifierId(operator.getOperatorId());
            save(ticket);
            isChanged = true;
        } else if (req.getPatch() != null) {
            // CAS 条件 / 显式置空：patch 只声明 set 与附加条件，id 与修改人由服务补齐
            LambdaUpdateWrapper<Ticket> uw = Wrappers.<Ticket>lambdaUpdate()
                    .eq(Ticket::getId, ticket.getId());
            req.getPatch().accept(uw);
            uw.set(Ticket::getModifier, operator.getOperatorName())
                    .set(Ticket::getModifierId, operator.getOperatorId());
            isChanged = update(uw);
        } else {
            // 局部更新：只写非 null 字段；除 id 外全 null 时不写库（避免拼出非法 SQL）
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(ticket, "id");
            ticket.setModifier(operator.getOperatorName());
            ticket.setModifierId(operator.getOperatorId());
            isChanged = nonNullContent && updateById(ticket);
        }

        // SLA 档案：与主档同事务落库；计时动作由 TicketSlaService 在写库前按序执行
        if (req.getSla() != null) {
            TicketSla sla = req.getSla();
            if (sla.getTicketId() == null) {
                sla.setTicketId(ticket.getId());
            }
            ticketSlaService.upsert(TicketSlaService.UpsertReq.builder()
                    .sla(sla)
                    .operator(operator)
                    .actions(req.getSlaActions())
                    .build());
        }

        // 沟通记录：无 id 新增、有 id 更新，ticketId 一律以主档为准
        if (!CollectionUtils.isEmpty(req.getCommunications())) {
            for (TicketCommunication communication : req.getCommunications()) {
                if (communication == null) {
                    continue;
                }
                communication.setTicketId(ticket.getId());
                ticketCommunicationService.upsert(TicketCommunicationService.UpsertReq.builder()
                        .communication(communication)
                        .scene(req.getScene())
                        .operator(operator)
                        .build());
            }
        }

        TicketDTO upserted = requireTicket(ticket.getId());
        if (isChanged) {
            eventProducer.send(TicketEventCode.TICKET_UPSERTED,
                    TicketUpsertedPayload.builder().newValue(upserted).oldValue(exist).build());
            // 状态变更单独发事件：仅主档真实写库且前后状态不同时发布，供下游按状态驱动编排
            Ticket.Status oldStatus = exist == null ? null : exist.getStatus();
            Ticket.Status newStatus = upserted.getStatus();
            if (oldStatus != newStatus) {
                eventProducer.send(TicketEventCode.TICKET_STATUS_CHANGED,
                        TicketStatusChangedPayload.builder()
                                .ticketId(upserted.getId())
                                .ticketCode(upserted.getCode())
                                .oldStatus(oldStatus)
                                .newStatus(newStatus)
                                .build());
            }
        }
        UpsertDTO.UpsertDTOBuilder result = UpsertDTO.builder()
                .ticket(upserted)
                .changed(isChanged)
                .sla(upserted.getSla());
        if (!CollectionUtils.isEmpty(req.getCommunications())) {
            result.communications(ticketCommunicationService.list(TicketCommunicationService.ListReq.builder()
                    .ticketId(ticket.getId()).limitSize(200).build()));
        }
        return result.build();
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
        Map<Long, TicketSlaService.TicketSlaDTO> slaMap = ticketSlaService.list(
                        TicketSlaService.ListReq.builder()
                                .ticketIds(Set.copyOf(ticketIds))
                                .limitSize(ticketIds.size())
                                .build()).stream()
                .collect(Collectors.toMap(TicketSla::getTicketId, beanConverter::fromSla,
                        (left, right) -> left));
        records.forEach(record -> record.setSla(slaMap.get(record.getId())));
    }
}
