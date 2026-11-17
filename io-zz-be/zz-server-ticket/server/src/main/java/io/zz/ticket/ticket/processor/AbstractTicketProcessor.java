package io.zz.ticket.ticket.processor;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.flow.api.WorkGroupApi;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSla;
import io.zz.ticket.ticket.event.inner.TicketEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketUpsertedPayload;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketService;
import io.zz.ticket.ticket.service.TicketSlaService;
import io.zz.ticket.ticket.service.TicketTypeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 工单动作处理器基类：统一操作人校验、工单落库、SLA 计时、变更事件与常用业务口径。
 * <p>
 * 子类只写自己的动作逻辑；工单表所有写入走本类的 insertTicket / updateTicket，保证创建/修改人、
 * 事件与并发 CAS 口径一致；SLA 动作统一经 {@link #slaAction} 落库，审批结果回写与自动分派
 * 作为公共编排在这里实现，供多个动作复用。
 */
@Slf4j
public abstract class AbstractTicketProcessor implements TicketProcessor {

    protected final TicketService ticketService;
    protected final TicketMapper ticketMapper;
    protected final TicketSlaService ticketSlaService;
    protected final TicketTypeService ticketTypeService;
    protected final TicketCategoryService ticketCategoryService;
    protected final WorkGroupApi workGroupApi;
    protected final EventProducer eventProducer;

    protected AbstractTicketProcessor(TicketService ticketService,
                                      TicketMapper ticketMapper,
                                      TicketSlaService ticketSlaService,
                                      TicketTypeService ticketTypeService,
                                      TicketCategoryService ticketCategoryService,
                                      WorkGroupApi workGroupApi,
                                      EventProducer eventProducer) {
        this.ticketService = ticketService;
        this.ticketMapper = ticketMapper;
        this.ticketSlaService = ticketSlaService;
        this.ticketTypeService = ticketTypeService;
        this.ticketCategoryService = ticketCategoryService;
        this.workGroupApi = workGroupApi;
        this.eventProducer = eventProducer;
    }

    /** 写操作必须已登录：动作自己给出业务化的提示语。 */
    protected Long requireOperatorId(WebOperator operator, String msg) {
        Zssert.checkNonNull(operator.getOperatorId(), msg);
        return operator.getOperatorId();
    }

    /** 按工单ID加载（含 SLA 档案），查不到由入口统一抛实体不存在。 */
    protected TicketService.TicketDTO requireTicket(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "工单ID不能为空");
        return ticketService.list(TicketService.ListReq.builder().id(id).limitSize(1).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /** 动作结束统一回查最新工单，避免手工拼接返回对象（状态 / 修改人由 DB 决定）。 */
    protected TicketService.TicketDTO reload(Long id) {
        return ticketService.list(TicketService.ListReq.builder().id(id).build())
                .stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }

    // ===== 统一写入口 =====

    /** 新建工单：创建 / 修改人由基类补齐，id 由 mapper 回填。 */
    protected void insertTicket(Ticket ticket, WebOperator operator) {
        ticket.setCreator(operator.getOperatorName());
        ticket.setCreatorId(operator.getOperatorId());
        ticket.setModifier(operator.getOperatorName());
        ticket.setModifierId(operator.getOperatorId());
        ticketMapper.insert(ticket);
    }

    /**
     * 局部更新工单：只写非 null 字段；除 id 外全 null 时不写库（避免 MyBatis-Plus 拼出非法 SQL）。
     */
    protected boolean updateTicket(Ticket ticket, WebOperator operator) {
        if (!MybatisPlusHelper.nonNullContent(ticket, "id")) {
            return false;
        }
        ticket.setModifier(operator.getOperatorName());
        ticket.setModifierId(operator.getOperatorId());
        return ticketMapper.updateById(ticket) > 0;
    }

    /**
     * 按 ID 回写工单字段：patch 里可带额外 CAS 条件（如 assignee_id is null），
     * 修改人由基类统一补齐，返回是否命中记录。
     */
    protected boolean updateTicket(Long id, WebOperator operator,
                                   Consumer<LambdaUpdateWrapper<Ticket>> patch) {
        LambdaUpdateWrapper<Ticket> uw = Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, id);
        patch.accept(uw);
        uw.set(Ticket::getModifier, operator.getOperatorName());
        uw.set(Ticket::getModifierId, operator.getOperatorId());
        return ticketMapper.update(null, uw) > 0;
    }

    /**
     * 执行 SLA 计时动作并落库；工单未启用 SLA（无档案）时静默跳过。
     * 多个动作按传入顺序在同一次 upsert 中执行、一次落库。
     */
    protected void slaAction(TicketService.TicketDTO ticket, WebOperator operator,
                             TicketSlaService.Action... actions) {
        if (ticket.getSla() == null || actions.length == 0) {
            return;
        }
        ticketSlaService.upsert(TicketSlaService.UpsertReq.builder()
                .sla(ticket.getSla())
                .operator(operator)
                .actions(Arrays.asList(actions))
                .build());
    }

    protected boolean isTerminal(Ticket.Status status) {
        return status == Ticket.Status.RESOLVED || status == Ticket.Status.CLOSED;
    }

    /** 认领 / 分派 / 自动分派只允许在未完结且未审批的状态执行。 */
    protected void requireActiveStatus(TicketService.TicketDTO ticket, String actionName) {
        Zssert.isTrue(ticket.getStatus() == Ticket.Status.PENDING
                        || ticket.getStatus() == Ticket.Status.PROCESSING,
                ResultCode.INVALID_PARAMS, "当前工单状态不允许" + actionName);
    }

    /** 从 flow 读取启用组成员；组不存在 / 已禁用 / 无成员统一拒绝，不降级放行。 */
    protected List<WorkGroupApi.MemberDTO> requireGroupMembers(Long groupId, String errorMsg) {
        Zssert.checkNonNull(groupId, ResultCode.INVALID_PARAMS, "工作组ID不能为空");
        List<WorkGroupApi.MemberDTO> members = workGroupApi.members(
                WorkGroupApi.MemberUserIdsReq.builder().groupIds(Set.of(groupId)).build());
        Zssert.isTrue(!CollectionUtils.isEmpty(members), ResultCode.INVALID_PARAMS, errorMsg);
        return members;
    }

    /** 工单状态变化对应的 SLA 计时动作；无变化时返回 null。 */
    protected TicketSlaService.Action slaActionFor(Ticket.Status from, Ticket.Status to) {
        if (isTerminal(to)) {
            return TicketSlaService.Action.RESOLVE;
        }
        if (from == Ticket.Status.APPROVING && to != Ticket.Status.APPROVING) {
            return TicketSlaService.Action.RESUME;
        }
        if (to == Ticket.Status.APPROVING && from != Ticket.Status.APPROVING) {
            return TicketSlaService.Action.PAUSE;
        }
        return null;
    }

    /** 按工单类型补全分类/优先级/工作组/类型名称快照；未传 typeId 时不做处理。 */
    protected TicketTypeService.TicketTypeDTO applyTypeDefaults(Ticket ticket) {
        if (ticket.getTypeId() == null) {
            return null;
        }
        TicketTypeService.TicketTypeDTO type = ticketTypeService.detail(ticket.getTypeId());
        Zssert.isTrue(type.getStatus() == EnableEnum.ENABLE,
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

    // ===== 多动作共用编排 =====

    /**
     * 自动分派核心逻辑（不含分布式锁）：按策略从工作组选人，CAS 更新处理人并记响应时间。
     * <p>
     * UPSERT 在建单时的按类型自动分派直接调用本方法；AUTO_ASSIGN 动作在外层加锁后调用。
     */
    protected TicketService.UpsertDTO doAutoAssign(Long ticketId, Long groupIdReq, String groupNameReq,
                                                   TicketService.AutoAssignStrategy strategy,
                                                   WebOperator operator) {
        TicketService.AutoAssignStrategy actual = strategy == null
                ? TicketService.AutoAssignStrategy.LEAST_LOAD : strategy;
        Zssert.isTrue(actual == TicketService.AutoAssignStrategy.LEAST_LOAD,
                ResultCode.INVALID_PARAMS, "暂不支持的分派策略");

        TicketService.TicketDTO ticket = requireTicket(ticketId);
        Zssert.isTrue(!isTerminal(ticket.getStatus()) && ticket.getStatus() != Ticket.Status.APPROVING,
                ResultCode.INVALID_PARAMS, "当前工单状态不允许自动分派");
        Zssert.isTrue(ticket.getAssigneeId() == null,
                ResultCode.INVALID_PARAMS, "该工单已有处理人，请使用分派接口转派");

        Long groupId = groupIdReq != null ? groupIdReq : ticket.getHandleWorkGroupId();
        Zssert.checkNonNull(groupId, ResultCode.INVALID_PARAMS, "工单未分派到工作组，无法自动分配");
        String groupName = groupNameReq != null ? groupNameReq : ticket.getHandleWorkGroupName();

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

        boolean changed = updateTicket(ticketId, operator, uw -> uw
                .isNull(Ticket::getAssigneeId)
                .set(Ticket::getAssigneeId, selected.getUserId())
                .set(Ticket::getAssigneeName, assigneeName)
                .set(Ticket::getHandleWorkGroupId, groupId)
                .set(Ticket::getHandleWorkGroupName, groupName)
                .set(Ticket::getStatus, Ticket.Status.PROCESSING)
                .set(Ticket::getFeature, ticket.getFeature()));
        Zssert.isTrue(changed, ResultCode.INVALID_PARAMS, "工单已被其他操作处理，请刷新后重试");
        // 条件更新成功后才落响应时间，避免并发下把未真正分派成功的工单标记为已响应
        slaAction(ticket, operator, TicketSlaService.Action.RESPOND);

        return TicketService.UpsertDTO.builder().ticket(reload(ticketId)).build();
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
        for (Map<String, Object> row : ticketMapper.selectMaps(query)) {
            Object assignee = Optional.ofNullable(row.get("assignee_id")).orElseGet(() -> row.get("ASSIGNEE_ID"));
            Object count = Optional.ofNullable(row.get("cnt")).orElseGet(() -> row.get("CNT"));
            if (assignee instanceof Number && count != null) {
                loads.put(((Number) assignee).longValue(), toLong(count));
            }
        }
        return loads;
    }

    /**
     * 按流程终态回写工单状态：APPROVED → RESOLVED；REJECTED / CANCELLED → PROCESSING。
     * 供 APPLY_FLOW_RESULT 动作与 SYNC_FLOW_STATUS 动作共用，保证口径一致。
     */
    protected void applyFlowResult(Long instanceId, String flowStatus, WebOperator operator) {
        Zssert.checkNonNull(instanceId, ResultCode.INVALID_PARAMS, "流程实例ID不能为空");
        Zssert.checkStringNotEmpty(flowStatus, ResultCode.INVALID_PARAMS, "流程状态不能为空");
        Ticket ticket = ticketMapper.selectOne(Wrappers.<Ticket>lambdaQuery()
                .eq(Ticket::getFlowInstanceId, instanceId));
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
        if (ticket.getStatus() != Ticket.Status.APPROVING) {
            log.info("[ticket] 工单 {} 当前状态 {}，忽略流程实例 {} 的终态回写",
                    ticket.getId(), ticket.getStatus(), instanceId);
            return;
        }

        TicketService.TicketDTO oldValue = ticketService.list(TicketService.ListReq.builder()
                        .id(ticket.getId()).limitSize(1).build())
                .stream().findFirst().orElse(null);
        TicketSla sla = ticketSlaService.list(TicketSlaService.ListReq.builder()
                        .ticketId(ticket.getId())
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
        if (sla != null) {
            ticketSlaService.upsert(TicketSlaService.UpsertReq.builder()
                    .sla(sla)
                    .operator(operator)
                    .actions(List.of(next == Ticket.Status.RESOLVED
                            ? TicketSlaService.Action.RESOLVE : TicketSlaService.Action.RESUME))
                    .build());
        }
        boolean changed = updateTicket(ticket.getId(), operator, uw -> uw
                .eq(Ticket::getStatus, Ticket.Status.APPROVING)
                .set(Ticket::getStatus, next)
                .set(Ticket::getFlowStatus, flowStatus));
        if (!changed) {
            log.info("[ticket] 工单 {} 已被其他操作处理，跳过流程实例 {} 的终态回写",
                    ticket.getId(), instanceId);
            return;
        }
        eventProducer.send(TicketEventCode.TICKET_UPSERTED,
                TicketUpsertedPayload.builder()
                        .newValue(reload(ticket.getId()))
                        .oldValue(oldValue)
                        .build());
    }

    private long toLong(Object value) {
        return value instanceof Number number
                ? number.longValue()
                : Long.parseLong(String.valueOf(value));
    }
}
