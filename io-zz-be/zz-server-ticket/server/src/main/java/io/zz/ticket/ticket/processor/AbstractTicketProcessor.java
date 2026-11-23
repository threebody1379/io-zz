package io.zz.ticket.ticket.processor;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.flow.api.WorkGroupApi;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.ticket.ticket.dao.TicketMapper;
import io.zz.ticket.ticket.entity.Ticket;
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
 * 工单动作处理器基类：统一操作人校验、常用业务口径与多个动作共用的编排。
 * <p>
 * 所有落库（工单主档、SLA 计时、审计字段、变更事件）统一由 {@link TicketService#upsert} 完成；
 * 本类只提供 {@link #upsertTicket} 便捷入口与查询辅助，mapper 仅用于只读统计 / 反查，
 * 审批结果回写与自动分派作为公共编排在这里实现，供多个动作复用。
 */
@Slf4j
public abstract class AbstractTicketProcessor implements TicketProcessor {

    protected final TicketService ticketService;
    protected final TicketMapper ticketMapper;
    protected final TicketSlaService ticketSlaService;
    protected final TicketTypeService ticketTypeService;
    protected final TicketCategoryService ticketCategoryService;
    protected final WorkGroupApi workGroupApi;
    protected final TicketPersonResolver personResolver;

    protected AbstractTicketProcessor(TicketService ticketService,
                                      TicketMapper ticketMapper,
                                      TicketSlaService ticketSlaService,
                                      TicketTypeService ticketTypeService,
                                      TicketCategoryService ticketCategoryService,
                                      WorkGroupApi workGroupApi,
                                      TicketPersonResolver personResolver) {
        this.ticketService = ticketService;
        this.ticketMapper = ticketMapper;
        this.ticketSlaService = ticketSlaService;
        this.ticketTypeService = ticketTypeService;
        this.ticketCategoryService = ticketCategoryService;
        this.workGroupApi = workGroupApi;
        this.personResolver = personResolver;
    }

    /** 写操作必须能定位到当前人员：动作自己给出业务化的提示语。 */
    protected Long requirePersonId(WebOperator operator, String msg) {
        return personResolver.requirePersonId(operator, msg);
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

    // ===== 统一写入口：全部委托 TicketService.upsert =====

    /**
     * 动作写库统一入口：工单主档 patch + SLA 计时动作一次提交。
     * <p>
     * patch 可带 CAS 条件与显式置空；SLA 档案取入口预加载的旧值，未启用 SLA 时服务静默跳过。
     * 审计字段、变更事件与回查都由 {@link TicketService#upsert} 统一负责。
     */
    protected TicketService.UpsertDTO upsertTicket(TicketService.TicketDTO current, WebOperator operator,
                                                   Consumer<LambdaUpdateWrapper<Ticket>> patch,
                                                   TicketSlaService.Action... actions) {
        return ticketService.upsert(TicketService.UpsertReq.builder()
                .ticket(Ticket.builder().id(current.getId()).build())
                .sla(current.getSla())
                .slaActions(actions.length == 0 ? null : Arrays.asList(actions))
                .patch(patch)
                .operator(operator)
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
                WorkGroupApi.MemberPersonIdsReq.builder().groupIds(Set.of(groupId)).build());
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

        TicketService.TicketDTO ticket = requireTicket(ticketId);
        Zssert.isTrue(!isTerminal(ticket.getStatus()) && ticket.getStatus() != Ticket.Status.APPROVING,
                ResultCode.INVALID_PARAMS, "当前工单状态不允许自动分派");
        Zssert.isTrue(ticket.getAssigneePersonId() == null,
                ResultCode.INVALID_PARAMS, "该工单已有处理人，请使用分派接口转派");

        Long groupId = groupIdReq != null ? groupIdReq : ticket.getHandleWorkGroupId();
        Zssert.checkNonNull(groupId, ResultCode.INVALID_PARAMS, "工单未分派到工作组，无法自动分配");
        String groupName = groupNameReq != null ? groupNameReq : ticket.getHandleWorkGroupName();

        List<WorkGroupApi.MemberDTO> members = workGroupApi.members(
                WorkGroupApi.MemberPersonIdsReq.builder().groupIds(Set.of(groupId)).build());
        Zssert.isTrue(!CollectionUtils.isEmpty(members),
                ResultCode.INVALID_PARAMS, "工作组无可用成员或工作组已禁用，无法自动分配");

        // 按 userId 去重保序：成员顺序来自 flow 的 member id 升序，作为负载并列时的稳定兜底
        Map<Long, WorkGroupApi.MemberDTO> memberMap = new LinkedHashMap<>();
        for (WorkGroupApi.MemberDTO member : members) {
            if (member != null && member.getPersonId() != null) {
                memberMap.putIfAbsent(member.getPersonId(), member);
            }
        }
        Zssert.isTrue(!memberMap.isEmpty(),
                ResultCode.INVALID_PARAMS, "工作组无可用成员，无法自动分配");

        WorkGroupApi.MemberDTO selected = switch (actual) {
            case LEAST_LOAD -> selectLeastLoaded(memberMap);
            case ROUND_ROBIN -> selectRoundRobin(memberMap);
        };
        String assigneePersonName = selected.getPersonName() != null
                ? selected.getPersonName() : String.valueOf(selected.getPersonId());

        TicketService.UpsertDTO result = upsertTicket(ticket, operator, uw -> uw
                .isNull(Ticket::getAssigneePersonId)
                .set(Ticket::getAssigneePersonId, selected.getPersonId())
                .set(Ticket::getAssigneePersonName, assigneePersonName)
                .set(Ticket::getHandleWorkGroupId, groupId)
                .set(Ticket::getHandleWorkGroupName, groupName)
                .set(Ticket::getStatus, Ticket.Status.PROCESSING)
                .set(Ticket::getFeature, ticket.getFeature()),
                TicketSlaService.Action.RESPOND);
        Zssert.isTrue(result.isChanged(), ResultCode.INVALID_PARAMS, "工单已被其他操作处理，请刷新后重试");
        return result;
    }

    /** 最少负载：选未完结工单数最少者；并列保持 memberMap 的组成员顺序 */
    private WorkGroupApi.MemberDTO selectLeastLoaded(Map<Long, WorkGroupApi.MemberDTO> memberMap) {
        Map<Long, Long> loads = loadByAssignee(new ArrayList<>(memberMap.keySet()));
        return memberMap.values().stream()
                .min(Comparator.comparingLong(
                        (WorkGroupApi.MemberDTO m) -> loads.getOrDefault(m.getPersonId(), 0L)))
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }

    /**
     * 轮询：选组内最久未被分派工单者（按最近一次被分派的工单 ID 判定，未分派过的优先）。
     * 与 LEAST_LOAD 的区别是不看当前负载、只看历史分配顺序，避免成员负载波动时总是同一人。
     */
    private WorkGroupApi.MemberDTO selectRoundRobin(Map<Long, WorkGroupApi.MemberDTO> memberMap) {
        Map<Long, Long> lastTicketIds = new LinkedHashMap<>();
        QueryWrapper<Ticket> query = new QueryWrapper<Ticket>()
                .select("assignee_person_id, max(id) as last_ticket_id")
                .in("assignee_person_id", memberMap.keySet())
                .isNotNull("assignee_person_id")
                .groupBy("assignee_person_id");
        for (Map<String, Object> row : ticketMapper.selectMaps(query)) {
            Object assignee = Optional.ofNullable(row.get("assignee_person_id")).orElseGet(() -> row.get("ASSIGNEE_PERSON_ID"));
            Object lastId = Optional.ofNullable(row.get("last_ticket_id")).orElseGet(() -> row.get("LAST_TICKET_ID"));
            if (assignee instanceof Number number && lastId instanceof Number id) {
                lastTicketIds.put(number.longValue(), id.longValue());
            }
        }
        // 从未分派者（无记录）排最前；其余按最近工单 ID 升序，并列保持组成员顺序
        return memberMap.values().stream()
                .min(Comparator.comparingLong((WorkGroupApi.MemberDTO m) ->
                        lastTicketIds.getOrDefault(m.getPersonId(), -1L)))
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }

    /** 统计组内成员当前未完结工单数，按处理人分组（租户隔离由 DAO 插件自动追加） */
    private Map<Long, Long> loadByAssignee(List<Long> memberIds) {
        QueryWrapper<Ticket> query = new QueryWrapper<Ticket>()
                .select("assignee_person_id, count(*) as cnt")
                .in("assignee_person_id", memberIds)
                .in("status", List.of(Ticket.Status.PENDING.name(), Ticket.Status.PROCESSING.name(),
                        Ticket.Status.APPROVING.name()))
                .groupBy("assignee_person_id");
        Map<Long, Long> loads = new LinkedHashMap<>();
        for (Map<String, Object> row : ticketMapper.selectMaps(query)) {
            Object assignee = Optional.ofNullable(row.get("assignee_person_id")).orElseGet(() -> row.get("ASSIGNEE_PERSON_ID"));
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
        if (oldValue == null) {
            log.warn("[ticket] 工单 {} 不存在，跳过流程实例 {} 的终态回写", ticket.getId(), instanceId);
            return;
        }
        TicketService.UpsertDTO result = upsertTicket(oldValue, operator, uw -> uw
                        .eq(Ticket::getStatus, Ticket.Status.APPROVING)
                        .set(Ticket::getStatus, next)
                        .set(Ticket::getFlowStatus, flowStatus),
                next == Ticket.Status.RESOLVED
                        ? TicketSlaService.Action.RESOLVE : TicketSlaService.Action.RESUME);
        if (!result.isChanged()) {
            log.info("[ticket] 工单 {} 已被其他操作处理，跳过流程实例 {} 的终态回写",
                    ticket.getId(), instanceId);
        }
    }

    private long toLong(Object value) {
        return value instanceof Number number
                ? number.longValue()
                : Long.parseLong(String.valueOf(value));
    }
}
