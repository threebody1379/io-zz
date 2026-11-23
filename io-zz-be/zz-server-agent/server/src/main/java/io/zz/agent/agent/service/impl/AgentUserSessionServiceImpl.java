package io.zz.agent.agent.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.agent.agent.dao.AgentDslMapper;
import io.zz.agent.agent.dao.AgentUserMsgMapper;
import io.zz.agent.agent.dao.AgentUserSessionMapper;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.agent.entity.AgentUserSession;
import io.zz.agent.agent.event.inner.AgentEventCode;
import io.zz.agent.agent.event.inner.payload.AgentUserSessionUpsertedPayload;
import io.zz.agent.agent.service.AgentBeanConverter;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.agent.agent.service.AgentUserMsgService;
import io.zz.agent.agent.service.AgentUserSessionService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentUserSessionServiceImpl extends ServiceImpl<AgentUserSessionMapper, AgentUserSession> implements AgentUserSessionService {

    private static final String SESSION_KEY_SEPARATOR = "#";

    /**
     * 会话标题最大长度：取首条用户消息的前 N 个字符
     */
    private static final int TITLE_MAX_LENGTH = 16;

    private final EventProducer eventProducer;
    private final AgentBeanConverter beanConverter;
    private final AgentDslMapper agentMapper;
    private final AgentUserMsgMapper agentUserMsgMapper;

    /**
     * 按业务键 {@code agentId#accountId#threadId} 缓存会话：同一会话的后续请求直接命中缓存，不再回表。
     * loader 查不到返回 {@link Optional#empty()}（空值同样进缓存），调用方据此判断"首次发起会话"；
     * upsert 成功后主动 {@code put} 覆盖，避免空值过期前重复插入。
     */
    private final LoadingCache<String, Optional<AgentUserSessionDTO>> sessionCache = CacheBuilder.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(30))
            .maximumSize(10_000)
            .build(new CacheLoader<>() {
                @Override
                public Optional<AgentUserSessionDTO> load(String key) {
                    String[] parts = key.split(SESSION_KEY_SEPARATOR, 3);
                    return list(ListReq.builder()
                            .agentId(Long.valueOf(parts[0]))
                            .accountId(Long.valueOf(parts[1]))
                            .threadId(parts[2])
                            .limitSize(1)
                            .build()).stream().findFirst();
                }
            });

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        AgentUserSession session = req.getSession();
        Zssert.checkNonNull(session, "会话不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(session.getAgentId(), "智能体不能为空");
        Zssert.checkNonNull(session.getAccountId(), "账号不能为空");
        Zssert.checkStringNotEmpty(session.getThreadId(), ResultCode.INVALID_PARAMS, "会话id不能为空");
        Zssert.checkNonNull(agentMapper.selectById(session.getAgentId()),
                ResultCode.INVALID_PARAMS, "智能体不存在");

        AgentUserSessionDTO exist = Optional.ofNullable(session.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getAgentId(), session.getAgentId()),
                    ResultCode.INVALID_PARAMS, "智能体不能修改");
            Zssert.check(Objects.equals(exist.getAccountId(), session.getAccountId()),
                    ResultCode.INVALID_PARAMS, "账号不能修改");
            Zssert.check(Objects.equals(exist.getThreadId(), session.getThreadId()),
                    ResultCode.INVALID_PARAMS, "会话id不能修改");
        }

        boolean isChanged;
        if (session.getId() == null) {
            Zssert.check(count(Wrappers.<AgentUserSession>lambdaQuery()
                            .eq(AgentUserSession::getAgentId, session.getAgentId())
                            .eq(AgentUserSession::getAccountId, session.getAccountId())
                            .eq(AgentUserSession::getThreadId, session.getThreadId())) == 0,
                    ResultCode.INVALID_PARAMS, "会话已存在");
            session.setCreator(req.getOperator().getOperatorName());
            session.setCreatorId(req.getOperator().getOperatorId());
            // 标题仅首次创建时落库，后续不再修改
            session.setTitle(truncateTitle(session.getTitle()));
            isChanged = true;
            save(session);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(session, "id");
            isChanged = nonNullContent && updateById(session);
        }

        AgentUserSessionDTO upserted = list(ListReq.builder().id(session.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        // 写入缓存：同一会话的后续请求直接命中，不必再回表
        sessionCache.put(threadKey(upserted.getAgentId(), upserted.getAccountId(), upserted.getThreadId()),
                Optional.of(upserted));
        if (isChanged) {
            eventProducer.send(AgentEventCode.AGENT_USER_SESSION_UPSERTED,
                    AgentUserSessionUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .session(upserted)
                .build();
    }

    /**
     * 取会话：命中缓存直接返回；不存在时创建（标题取首条消息，截取交给 {@link #truncateTitle}）。
     */
    @Override
    public AgentUserSessionDTO getOrCreate(GetOrCreateReq req) {
        Zssert.checkNonNull(req, "请求不能为空");
        Zssert.checkNonNull(req.getAgentId(), "智能体不能为空");
        Zssert.checkNonNull(req.getAccountId(), "账号不能为空");
        Zssert.checkStringNotEmpty(req.getThreadId(), ResultCode.INVALID_PARAMS, "会话id不能为空");

        // 命中 LoadingCache 直接返回（不回表）；未命中说明是首次发起，走 upsert 创建
        return sessionCache.getUnchecked(threadKey(req.getAgentId(), req.getAccountId(), req.getThreadId()))
                .orElseGet(() -> upsert(UpsertReq.builder()
                        .session(AgentUserSession.builder()
                                .agentId(req.getAgentId())
                                .accountId(req.getAccountId())
                                .threadId(req.getThreadId())
                                .title(req.getTitle())
                                .build())
                        .operator(req.getOperator())
                        .scene("发起新的会话")
                        .build()).getSession());
    }

    /**
     * 会话标题截取：去首尾空白后取前 {@value #TITLE_MAX_LENGTH} 个字符，按 code point 截断，
     * 避免把 emoji 等代理对截成半个字符。
     */
    static String truncateTitle(String title) {
        if (title == null) {
            return null;
        }
        String text = title.strip();
        if (text.codePointCount(0, text.length()) <= TITLE_MAX_LENGTH) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, TITLE_MAX_LENGTH));
    }

    private static String threadKey(Long agentId, Long accountId, String threadId) {
        return agentId + SESSION_KEY_SEPARATOR + accountId + SESSION_KEY_SEPARATOR + threadId;
    }

    @Override
    public IPage<AgentUserSessionDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<AgentUserSession> wrapper = req.toQueryWrapper();
        IPage<AgentUserSession> page = page(PageConverter.toMybatis(req, AgentUserSession.class), wrapper);

        IPage<AgentUserSessionDTO> res = page.convert(beanConverter::fromAgentUserSession);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<AgentUserSessionDTO> list(ListReq req) {
        QueryWrapper<AgentUserSession> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<AgentUserSessionDTO> list = list(wrapper).stream()
                .map(beanConverter::fromAgentUserSession)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 关联数据一律批量查 + 转 Map，禁止在循环里查库。
     */
    private void assemble(List<AgentUserSessionDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (BooleanUtils.isTrue(req.getNeedAgent())) {
            Set<Long> agentIds = records.stream().map(AgentUserSession::getAgentId).collect(Collectors.toSet());
            Map<Long, AgentDslService.AgentDslDTO> agents = agentMapper
                    .selectList(Wrappers.<AgentDsl>lambdaQuery()
                            .in(AgentDsl::getId, agentIds)
                            .last("limit 10000"))
                    .stream()
                    .collect(Collectors.toMap(AgentDsl::getId, beanConverter::fromAgent, (a, b) -> a));
            records.forEach(e -> e.setAgent(agents.get(e.getAgentId())));
        }
        if (BooleanUtils.isTrue(req.getNeedMsg())) {
            Set<Long> sessionIds = records.stream().map(AgentUserSession::getId).collect(Collectors.toSet());
            Map<Long, List<AgentUserMsgService.AgentUserMsgDTO>> msgs = agentUserMsgMapper
                    .selectList(Wrappers.<AgentUserMsg>lambdaQuery()
                            .in(AgentUserMsg::getSessionId, sessionIds)
                            .last("limit 10000")
                            // 按 id 正序即对话顺序，前端直接从上到下渲染
                            .orderByAsc(AgentUserMsg::getId))
                    .stream()
                    .map(beanConverter::fromAgentUserMsg)
                    .collect(Collectors.groupingBy(AgentUserMsg::getSessionId));
            records.forEach(e -> e.setMsgs(msgs.get(e.getId())));
        }
    }
}
