package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketType;
import io.zz.ticket.ticket.event.inner.TicketEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketUpsertedPayload;
import io.zz.ticket.ticket.service.BeanConverter;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketSlaService;
import io.zz.flow.api.FlowInstanceApi;
import io.zz.flow.api.FlowTemplateApi;
import io.zz.flow.api.WorkGroupApi;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.lock.DistributedLock;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketTypeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TicketServiceImpl extends ServiceImpl<TicketMapper, Ticket> implements TicketService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final FlowInstanceApi flowInstanceApi;
    private final FlowTemplateApi flowTemplateApi;
    private final WorkGroupApi workGroupApi;
    private final TicketTypeService ticketTypeService;
    private final TicketCategoryService ticketCategoryService;
    private final TicketSlaService ticketSlaService;
    private final DistributedLock distributedLock;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Ticket ticket = req.getTicket();
        Zssert.checkNonNull(ticket, "工单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        TicketTypeService.TicketTypeDTO ticketType = applyTypeDefaults(ticket);
        if (ticket.getCategoryId() != null) {
            Zssert.check(ticketCategoryService.exists(ticket.getCategoryId()),
                    ResultCode.INVALID_PARAMS, "工单分类不存在");
        }

        // 旧值：用于特性位叠加与事件 oldValue
        TicketDTO exist = Optional.ofNullable(ticket.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Ticket::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            ticket.setFeature(feature);
        }

        boolean isChanged;
        if (ticket.getId() == null) {
            ticket.setCreator(req.getOperator().getOperatorName());
            ticket.setCreatorId(req.getOperator().getOperatorId());
            ticket.setModifier(req.getOperator().getOperatorName());
            ticket.setModifierId(req.getOperator().getOperatorId());
            // 未指定处理人且未派到工作组时默认当前登录人；派到工作组时保持未指派，供认领/自动分派
            if (ticket.getAssigneeId() == null && ticket.getHandleWorkGroupId() == null) {
                ticket.setAssigneeId(req.getOperator().getOperatorId());
                ticket.setAssigneeName(req.getOperator().getOperatorName());
            }
            ticketSlaService.init(ticket);
            isChanged = true;
            save(ticket);
            if (ticketType != null
                    && TicketType.DISPATCH_LEAST_LOAD.equals(ticketType.getDefaultDispatchStrategy())
                    && ticket.getHandleWorkGroupId() != null
                    && ticket.getAssigneeId() == null) {
                try {
                    doAutoAssign(AutoAssignReq.builder()
                            .id(ticket.getId())
                            .handleWorkGroupId(ticket.getHandleWorkGroupId())
                            .handleWorkGroupName(ticket.getHandleWorkGroupName())
                            .strategy(TicketService.AutoAssignStrategy.LEAST_LOAD)
                            .operator(req.getOperator())
                            .build());
                } catch (RuntimeException e) {
                    log.warn("[ticket] 工单 {} 按类型自动分配失败，保持待认领：{}", ticket.getId(), e.getMessage());
                }
            }
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(ticket, "id");
            ticket.setModifier(req.getOperator().getOperatorName());
            ticket.setModifierId(req.getOperator().getOperatorId());
            if (exist != null && ticket.getStatus() != null && ticket.getStatus() != exist.getStatus()) {
                Ticket base = exist;
                if (isTerminal(ticket.getStatus())) {
                    ticketSlaService.onResolve(base);
                } else {
                    if (exist.getStatus() == Ticket.Status.APPROVING
                            && ticket.getStatus() != Ticket.Status.APPROVING) {
                        ticketSlaService.onResume(base);
                    }
                    if (ticket.getStatus() == Ticket.Status.APPROVING
                            && exist.getStatus() != Ticket.Status.APPROVING) {
                        ticketSlaService.onPause(base);
                    }
                }
                applySla(base, ticket);
            }
            isChanged = nonNullContent && updateById(ticket);
        }

        TicketDTO upserted = list(ListReq.builder().id(ticket.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(TicketEventCode.TICKET_UPSERTED,
                    TicketUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .ticket(upserted)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ApprovalDTO submitApproval(SubmitApprovalReq req) {
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "工单ID不能为空");
        Zssert.checkNonNull(req.getOperator(), ResultCode.INVALID_PARAMS, "操作人不能为空");

        TicketDTO ticket = list(ListReq.builder().id(req.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.isTrue(ticket.getStatus() == Ticket.Status.PROCESSING,
                ResultCode.INVALID_PARAMS, "仅处理中的工单可提交审批");
        Zssert.isTrue(ticket.getFlowInstanceId() == null,
                ResultCode.INVALID_PARAMS, "该工单已挂接审批流，不可重复提交");

        Long templateId = req.getTemplateId();
        if (templateId == null) {
            Zssert.checkNonNull(ticket.getTypeId(), ResultCode.INVALID_PARAMS,
                    "工单未关联类型且未指定流程模板ID");
            TicketTypeService.TicketTypeDTO type = ticketTypeService.detail(ticket.getTypeId());
            Zssert.isTrue(type.getStatus() == io.zz.support.common.enums.EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "该工单类型已禁用");
            Zssert.checkStringNotEmpty(type.getFlowTemplateCode(), ResultCode.INVALID_PARAMS,
                    "工单类型[%s]未绑定审批流程", type.getName());
            FlowTemplateApi.TemplateDTO template = flowTemplateApi.getByCode(
                    FlowTemplateApi.ByCodeReq.builder().code(type.getFlowTemplateCode()).build());
            Zssert.checkNonNull(template, ResultCode.NETWORK_FAILURE, "流程模板查询失败");
            Zssert.checkStringNotEmpty(template.getFlowableDefId(), ResultCode.INVALID_PARAMS,
                    "流程模板[%s]尚未发布", type.getFlowTemplateCode());
            templateId = template.getId();
        }

        FlowInstanceApi.StartResponse startResp = flowInstanceApi.start(FlowInstanceApi.StartReq.builder()
                .templateId(templateId)
                .title(ticket.getTitle())
                .formData(req.getFormData())
                .build());
        Zssert.checkNonNull(startResp, ResultCode.NETWORK_FAILURE, "发起流程失败");
        FlowInstanceApi.InstanceResult instance = startResp.getInstance();
        Zssert.checkNonNull(instance, ResultCode.NETWORK_FAILURE, "发起流程失败");

        ticketSlaService.onPause(ticket);
        Ticket update = new Ticket();
        update.setId(ticket.getId());
        update.setFlowInstanceId(instance.getId());
        update.setFlowStatus(instance.getStatus());
        update.setStatus(Ticket.Status.APPROVING);
        update.setModifier(req.getOperator().getOperatorName());
        update.setModifierId(req.getOperator().getOperatorId());
        applySla(ticket, update);
        updateById(update);

        TicketDTO updated = list(ListReq.builder().id(ticket.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return ApprovalDTO.builder()
                .ticket(updated)
                .instance(instance)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO cancelApproval(Long id, WebOperator operator) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "工单ID不能为空");
        Zssert.checkNonNull(operator, ResultCode.INVALID_PARAMS, "操作人不能为空");
        TicketDTO ticket = list(ListReq.builder().id(id).build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.checkNonNull(ticket.getFlowInstanceId(), ResultCode.INVALID_PARAMS, "该工单未挂接审批流，无需撤销");

        flowInstanceApi.cancel(FlowInstanceApi.CancelReq.builder().id(ticket.getFlowInstanceId()).build());

        ticketSlaService.onResume(ticket);
        Ticket update = new Ticket();
        update.setId(id);
        update.setFlowInstanceId(null);
        update.setFlowStatus(null);
        update.setStatus(Ticket.Status.PROCESSING);
        update.setModifier(operator.getOperatorName());
        update.setModifierId(operator.getOperatorId());
        applySla(ticket, update);
        updateById(update);

        TicketDTO updated = list(ListReq.builder().id(id).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().ticket(updated).build();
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
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO syncFlowStatus(Long id) {
        FlowInstanceApi.InstanceResult instance = flowProgress(id);
        if (instance != null) {
            applyFlowResult(instance.getId(), instance.getStatus());
        }
        TicketDTO updated = list(ListReq.builder().id(id).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().ticket(updated).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void applyFlowResult(Long instanceId, String flowStatus) {
        Zssert.checkNonNull(instanceId, ResultCode.INVALID_PARAMS, "流程实例ID不能为空");
        Zssert.checkStringNotEmpty(flowStatus, ResultCode.INVALID_PARAMS, "流程状态不能为空");
        Ticket ticket = lambdaQuery().eq(Ticket::getFlowInstanceId, instanceId).one();
        if (ticket == null) {
            log.warn("[ticket] 未找到关联流程实例 {} 的工单，跳过状态回写", instanceId);
            return;
        }
        Ticket.Status next;
        switch (flowStatus) {
            case "APPROVED" -> next = Ticket.Status.RESOLVED;
            case "REJECTED", "CANCELLED" -> next = Ticket.Status.PROCESSING;
            default -> {
                log.warn("[ticket] 流程实例 {} 状态 {} 不触发工单状态变更", instanceId, flowStatus);
                return;
            }
        }
        if (next == Ticket.Status.RESOLVED) {
            ticketSlaService.onResolve(ticket);
        } else {
            ticketSlaService.onResume(ticket);
        }
        Ticket update = new Ticket();
        update.setId(ticket.getId());
        update.setStatus(next);
        update.setFlowStatus(flowStatus);
        applySla(ticket, update);
        updateById(update);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO claim(Long id, WebOperator operator) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "工单ID不能为空");
        Zssert.checkNonNull(operator, ResultCode.INVALID_PARAMS, "操作人不能为空");
        Ticket ticket = list(ListReq.builder().id(id).build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.checkNonNull(ticket.getHandleWorkGroupId(), ResultCode.INVALID_PARAMS, "该工单未分派到工作组，无法认领");
        Zssert.isTrue(ticket.getAssigneeId() == null, ResultCode.INVALID_PARAMS, "该工单已被认领或已指派处理人");
        // 只认启用工作组；flow 不可用 / 组不存在 / 无成员一律拒绝认领，不降级放行
        List<Long> memberUserIds = workGroupApi.memberUserIds(WorkGroupApi.MemberUserIdsReq.builder()
                .groupIds(Set.of(ticket.getHandleWorkGroupId()))
                .build());
        Zssert.isTrue(memberUserIds != null && memberUserIds.contains(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "您不属于该工作组或工作组已禁用，无法认领");

        ticketSlaService.onRespond(ticket);
        Ticket update = new Ticket();
        update.setId(id);
        update.setAssigneeId(operator.getOperatorId());
        update.setAssigneeName(operator.getOperatorName());
        update.setStatus(Ticket.Status.PROCESSING);
        update.setModifier(operator.getOperatorName());
        update.setModifierId(operator.getOperatorId());
        applySla(ticket, update);
        updateById(update);

        TicketDTO updated = list(ListReq.builder().id(id).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().ticket(updated).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO assign(AssignReq req) {
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "工单ID不能为空");
        Zssert.checkNonNull(req.getOperator(), ResultCode.INVALID_PARAMS, "操作人不能为空");
        Zssert.isTrue(req.getAssigneeId() != null || req.getHandleWorkGroupId() != null,
                ResultCode.INVALID_PARAMS, "处理人或处理工作组至少指定一个");
        Ticket ticket = list(ListReq.builder().id(req.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        if (req.getAssigneeId() != null) {
            ticketSlaService.onRespond(ticket);
        }
        if (ticket.getStatus() == Ticket.Status.APPROVING) {
            ticketSlaService.onResume(ticket);
        }

        // 用 UpdateWrapper 显式 set：转派到工作组时需要把处理人置空（updateById 会忽略 null）
        LambdaUpdateWrapper<Ticket> uw = Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, req.getId())
                .set(Ticket::getHandleWorkGroupId, req.getHandleWorkGroupId())
                .set(Ticket::getHandleWorkGroupName, req.getHandleWorkGroupName())
                .set(Ticket::getAssigneeId, req.getAssigneeId())
                .set(Ticket::getAssigneeName, req.getAssigneeName())
                .set(Ticket::getRespondTime, ticket.getRespondTime())
                .set(Ticket::getRespondDeadline, ticket.getRespondDeadline())
                .set(Ticket::getResolveDeadline, ticket.getResolveDeadline())
                .set(Ticket::getSlaPausedAt, ticket.getSlaPausedAt())
                .set(Ticket::getSlaPausedMillis, ticket.getSlaPausedMillis())
                .set(Ticket::getFeature, ticket.getFeature())
                .set(Ticket::getModifier, req.getOperator().getOperatorName())
                .set(Ticket::getModifierId, req.getOperator().getOperatorId());
        if (req.getAssigneeId() != null) {
            uw.set(Ticket::getStatus, Ticket.Status.PROCESSING);
        } else {
            uw.set(Ticket::getStatus, Ticket.Status.PENDING);
        }
        update(uw);

        TicketDTO updated = list(ListReq.builder().id(req.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().ticket(updated).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO autoAssign(AutoAssignReq req) {
        Zssert.checkNonNull(req, ResultCode.INVALID_PARAMS, "请求不能为空");
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "工单ID不能为空");
        Zssert.checkNonNull(req.getOperator(), ResultCode.INVALID_PARAMS, "操作人不能为空");
        return distributedLock.execute("ticket:auto-assign", req.getId(), () -> doAutoAssign(req));
    }

    private UpsertDTO doAutoAssign(AutoAssignReq req) {
        TicketService.AutoAssignStrategy strategy = req.getStrategy() == null
                ? TicketService.AutoAssignStrategy.LEAST_LOAD : req.getStrategy();
        Zssert.isTrue(strategy == TicketService.AutoAssignStrategy.LEAST_LOAD,
                ResultCode.INVALID_PARAMS, "暂不支持的分派策略");

        Ticket ticket = list(ListReq.builder().id(req.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.isTrue(!isTerminal(ticket.getStatus()) && ticket.getStatus() != Ticket.Status.APPROVING,
                ResultCode.INVALID_PARAMS, "当前工单状态不允许自动分派");
        Zssert.isTrue(ticket.getAssigneeId() == null,
                ResultCode.INVALID_PARAMS, "该工单已有处理人，请使用分派接口转派");

        Long groupId = req.getHandleWorkGroupId() != null
                ? req.getHandleWorkGroupId() : ticket.getHandleWorkGroupId();
        Zssert.checkNonNull(groupId, ResultCode.INVALID_PARAMS, "工单未分派到工作组，无法自动分配");
        String groupName = req.getHandleWorkGroupName() != null
                ? req.getHandleWorkGroupName() : ticket.getHandleWorkGroupName();

        List<WorkGroupApi.MemberDTO> members = workGroupApi.members(
                WorkGroupApi.MemberUserIdsReq.builder().groupIds(Set.of(groupId)).build());
        Zssert.isTrue(!CollectionUtils.isEmpty(members),
                ResultCode.INVALID_PARAMS, "工作组无可用成员或工作组已禁用，无法自动分配");

        // 按 userId 去重保序：成员顺序来自 flow 的 member id 升序，作为负载并列时的稳定兜底
        Map<Long, WorkGroupApi.MemberDTO> memberMap = new LinkedHashMap<>();
        for (WorkGroupApi.MemberDTO member : members) {
            if (member != null && member.getUserId() != null) {
                memberMap.putIfAbsent(member.getUserId(), member);
            }
        }
        Zssert.isTrue(!memberMap.isEmpty(),
                ResultCode.INVALID_PARAMS, "工作组无可用成员，无法自动分配");

        Map<Long, Long> loads = loadByAssignee(new ArrayList<>(memberMap.keySet()));
        WorkGroupApi.MemberDTO selected = memberMap.values().stream()
                .sorted(Comparator.comparingLong(
                        (WorkGroupApi.MemberDTO m) -> loads.getOrDefault(m.getUserId(), 0L)))
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        String assigneeName = selected.getUserName() != null
                ? selected.getUserName() : String.valueOf(selected.getUserId());

        ticketSlaService.onRespond(ticket);
        LambdaUpdateWrapper<Ticket> uw = Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, req.getId())
                .isNull(Ticket::getAssigneeId)
                .set(Ticket::getAssigneeId, selected.getUserId())
                .set(Ticket::getAssigneeName, assigneeName)
                .set(Ticket::getHandleWorkGroupId, groupId)
                .set(Ticket::getHandleWorkGroupName, groupName)
                .set(Ticket::getStatus, Ticket.Status.PROCESSING)
                .set(Ticket::getModifier, req.getOperator().getOperatorName())
                .set(Ticket::getModifierId, req.getOperator().getOperatorId())
                .set(Ticket::getFeature, ticket.getFeature())
                .set(Ticket::getSlaConfigId, ticket.getSlaConfigId())
                .set(Ticket::getSlaLevel, ticket.getSlaLevel())
                .set(Ticket::getSlaResponseMinutes, ticket.getSlaResponseMinutes())
                .set(Ticket::getSlaResolveMinutes, ticket.getSlaResolveMinutes())
                .set(Ticket::getSlaWarnPercent, ticket.getSlaWarnPercent())
                .set(Ticket::getSlaEscalatePercent, ticket.getSlaEscalatePercent())
                .set(Ticket::getRespondDeadline, ticket.getRespondDeadline())
                .set(Ticket::getResolveDeadline, ticket.getResolveDeadline())
                .set(Ticket::getRespondTime, ticket.getRespondTime())
                .set(Ticket::getResolveTime, ticket.getResolveTime())
                .set(Ticket::getSlaPausedAt, ticket.getSlaPausedAt())
                .set(Ticket::getSlaPausedMillis, ticket.getSlaPausedMillis());
        Zssert.isTrue(update(uw), ResultCode.INVALID_PARAMS, "工单已被其他操作处理，请刷新后重试");

        TicketDTO updated = list(ListReq.builder().id(req.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().ticket(updated).build();
    }

    /** 统计组内成员当前未完结工单数，按处理人分组（租户隔离由 DAO 插件自动追加） */
    private Map<Long, Long> loadByAssignee(List<Long> memberIds) {
        QueryWrapper<Ticket> query = new QueryWrapper<Ticket>()
                .select("assignee_id, count(*) as cnt")
                .in("assignee_id", memberIds)
                .in("status", List.of(Ticket.Status.PENDING.name(), Ticket.Status.PROCESSING.name(),
                        Ticket.Status.APPROVING.name()))
                .groupBy("assignee_id");
        Map<Long, Long> loads = new LinkedHashMap<>();
        for (Map<String, Object> row : baseMapper.selectMaps(query)) {
            Object assignee = row.get("assignee_id");
            if (assignee == null) {
                assignee = row.get("ASSIGNEE_ID");
            }
            Object count = row.get("cnt");
            if (count == null) {
                count = row.get("CNT");
            }
            if (assignee instanceof Number && count != null) {
                loads.put(((Number) assignee).longValue(), toLong(count));
            }
        }
        return loads;
    }

    private long toLong(Object value) {
        return value instanceof Number number
                ? number.longValue()
                : Long.parseLong(String.valueOf(value));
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
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Ticket.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     * 工单当前为单表结构，无子表关联；后续如有「处理记录 / 附件」子等可在此按 groupingBy 批量回填。
     */
    private void assemble(List<TicketDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
    }

    /** 按工单类型补全分类/优先级/工作组/类型名称快照；未传 typeId 时不做处理 */
    private TicketTypeService.TicketTypeDTO applyTypeDefaults(Ticket ticket) {
        if (ticket.getTypeId() == null) {
            return null;
        }
        TicketTypeService.TicketTypeDTO type = ticketTypeService.detail(ticket.getTypeId());
        Zssert.isTrue(type.getStatus() == io.zz.support.common.enums.EnableEnum.ENABLE,
                ResultCode.INVALID_PARAMS, "该工单类型已禁用");
        ticket.setTypeName(type.getName());
        if (ticket.getCategoryId() == null) {
            ticket.setCategoryId(type.getCategoryId());
        }
        if (ticket.getPriority() == null) {
            ticket.setPriority(type.getDefaultPriority() == null
                    ? Ticket.Priority.NORMAL : type.getDefaultPriority());
        }
        if (ticket.getHandleWorkGroupId() == null && type.getDefaultWorkGroupId() != null) {
            ticket.setHandleWorkGroupId(type.getDefaultWorkGroupId());
            ticket.setHandleWorkGroupName(type.getDefaultWorkGroupName());
        }
        return type;
    }

    private boolean isTerminal(Ticket.Status status) {
        return status == Ticket.Status.RESOLVED || status == Ticket.Status.CLOSED;
    }

    /** 把 SLA 服务在完整实体上计算出的结果拷到只含变更字段的 update 对象 */
    private void applySla(Ticket source, Ticket target) {
        target.setFeature(source.getFeature());
        target.setSlaConfigId(source.getSlaConfigId());
        target.setSlaLevel(source.getSlaLevel());
        target.setSlaResponseMinutes(source.getSlaResponseMinutes());
        target.setSlaResolveMinutes(source.getSlaResolveMinutes());
        target.setSlaWarnPercent(source.getSlaWarnPercent());
        target.setSlaEscalatePercent(source.getSlaEscalatePercent());
        target.setRespondDeadline(source.getRespondDeadline());
        target.setResolveDeadline(source.getResolveDeadline());
        target.setRespondTime(source.getRespondTime());
        target.setResolveTime(source.getResolveTime());
        target.setSlaPausedAt(source.getSlaPausedAt());
        target.setSlaPausedMillis(source.getSlaPausedMillis());
    }
}
