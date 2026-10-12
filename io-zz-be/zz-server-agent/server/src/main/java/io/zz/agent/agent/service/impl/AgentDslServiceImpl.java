package io.zz.agent.agent.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.agent.agent.dao.AgentDslMapper;
import io.zz.agent.agent.dao.AgentKnowledgeMapper;
import io.zz.agent.agent.dao.AgentSkillMapper;
import io.zz.agent.agent.dao.AgentToolMapper;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentKnowledge;
import io.zz.agent.agent.entity.AgentSkill;
import io.zz.agent.agent.entity.AgentTool;
import io.zz.agent.agent.event.inner.AgentEventCode;
import io.zz.agent.agent.event.inner.payload.AgentDslUpsertedPayload;
import io.zz.agent.agent.service.AgentBeanConverter;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.agent.agent.service.AgentKnowledgeService;
import io.zz.agent.agent.service.AgentSkillService;
import io.zz.agent.agent.service.AgentToolService;
import io.zz.agent.mcp.dao.McpToolMapper;
import io.zz.agent.mcp.entity.McpTool;
import io.zz.agent.skill.dao.SkillMapper;
import io.zz.agent.skill.dao.SkillToolMapper;
import io.zz.agent.skill.entity.Skill;
import io.zz.agent.skill.entity.SkillTool;
import io.zz.agent.rag.dao.KnowledgeMapper;
import io.zz.agent.rag.entity.Knowledge;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentDslServiceImpl extends ServiceImpl<AgentDslMapper, AgentDsl> implements AgentDslService {

    private static final String TOOL_KEY_SEPARATOR = "#";

    private final EventProducer eventProducer;
    private final AgentBeanConverter beanConverter;
    private final AgentSkillMapper agentSkillMapper;
    private final AgentToolMapper agentToolMapper;
    private final SkillMapper skillMapper;
    private final SkillToolMapper skillToolMapper;
    private final McpToolMapper mcpToolMapper;
    private final AgentKnowledgeMapper agentKnowledgeMapper;
    private final KnowledgeMapper knowledgeMapper;

    /**
     * 按 code 缓存智能体全量配置（含技能/工具）。loader 查不到抛异常，异常不进缓存，
     * 下次调用会重新加载；upsert 实际变更时通过 {@code invalidate(code)} 主动失效。
     */
    private final LoadingCache<String, Optional<AgentDslDTO>> agentCodeCache = CacheBuilder.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(10))
            .build(new CacheLoader<>() {
                @Override
                public Optional<AgentDslDTO> load(String code) {
                    return list(AgentDslService.ListReq.builder()
                            .code(code)
                            .needSkills(true)
                            .needTools(true)
                            .needKnowledges(true)
                            .build()).stream()
                            .findFirst();
                }
            });

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        AgentDsl agent = req.getAgent();
        Zssert.checkNonNull(agent, "智能体不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于编码校验、特性位叠加与事件 oldValue
        AgentDslDTO exist = Optional.ofNullable(agent.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        // 特性位基于库中旧值叠加
        if (!CollectionUtils.isEmpty(req.getEnableFeatures()) || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(AgentDsl::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            agent.setFeature(feature);
        }

        boolean isChanged;
        if (agent.getId() == null) {
            Zssert.checkStringNotEmpty(agent.getName(), ResultCode.INVALID_PARAMS, "智能体名称不能为空");
            Zssert.checkNonNull(agent.getType(), "智能体类型不能为空");
            Zssert.check(count(Wrappers.<AgentDsl>lambdaQuery()
                            .eq(AgentDsl::getCode, agent.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "智能体编码[{}]已存在", agent.getCode());
            agent.setCode(UUIDBuilder.generateShortUuid());
            agent.setCreator(req.getOperator().getOperatorName());
            agent.setCreatorId(req.getOperator().getOperatorId());
            agent.setModifier(req.getOperator().getOperatorName());
            agent.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(agent);
        } else {
            agent.setCode(null);
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(agent, "id");
            agent.setModifier(req.getOperator().getOperatorName());
            agent.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(agent);
        }

        // 先解除显式指定的关联（先删后增，允许同一请求内"解除后再重新绑定"）
        isChanged |= removeSkills(req, agent.getId());
        isChanged |= removeTools(req, agent.getId());
        isChanged |= removeKnowledges(req, agent.getId());

        // 工具关联（先于技能：显式提交的工具优先落库，技能自带的工具再补充，避免重复报冲突）
        isChanged |= upsertTools(req, agent.getId());
        // 技能关联：必须先落主表，agent.getId() 之后才有值；新绑定技能自带的工具会一并绑定
        isChanged |= upsertSkills(req, agent.getId());
        // 知识库关联
        isChanged |= upsertKnowledges(req, agent.getId());

        AgentDslDTO upserted = list(ListReq.builder().id(agent.getId()).needSkills(true).needTools(true).needKnowledges(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            agentCodeCache.invalidate(upserted.getCode());
            eventProducer.send(AgentEventCode.AGENT_UPSERTED,
                    AgentDslUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .agent(upserted)
                .build();
    }

    @Override
    public Optional<AgentDslDTO> getByCode(String code) {
        Zssert.checkStringNotEmpty(code, "Agent编码不能为空");
        return agentCodeCache.getUnchecked(code);

    }

    @Override
    public IPage<AgentDslDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<AgentDsl> wrapper = req.toQueryWrapper();
        IPage<AgentDsl> page = page(PageConverter.toMybatis(req, AgentDsl.class), wrapper);

        IPage<AgentDslDTO> res = page.convert(beanConverter::fromAgent);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<AgentDslDTO> list(ListReq req) {
        QueryWrapper<AgentDsl> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<AgentDslDTO> list = list(wrapper).stream()
                .map(beanConverter::fromAgent)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 解除技能关联：传入 {@code disableSkills}（{@code agent_skill.id}）即删除对应子表记录。
     * <p>
     * 删除条件带 {@code agent_id}，不属于该智能体的 id 会被忽略（不会误删其它智能体的关联）。
     */
    private boolean removeSkills(UpsertReq req, Long agentId) {
        if (CollectionUtils.isEmpty(req.getDisableSkills())) {
            return false;
        }
        return agentSkillMapper.delete(Wrappers.<AgentSkill>lambdaQuery()
                .eq(AgentSkill::getAgentId, agentId)
                .in(AgentSkill::getId, req.getDisableSkills())) > 0;
    }

    /**
     * 解除工具关联：传入 {@code disableTools}（{@code agent_tool.id}）即删除对应子表记录。
     * <p>
     * 删除条件带 {@code agent_id}，不属于该智能体的 id 会被忽略（不会误删其它智能体的关联）。
     */
    private boolean removeTools(UpsertReq req, Long agentId) {
        if (CollectionUtils.isEmpty(req.getDisableTools())) {
            return false;
        }
        return agentToolMapper.delete(Wrappers.<AgentTool>lambdaQuery()
                .eq(AgentTool::getAgentId, agentId)
                .in(AgentTool::getId, req.getDisableTools())) > 0;
    }

    /**
     * 技能项：无 id 新增、有 id 更新；同一智能体下同一技能仅一条。
     */
    private boolean upsertSkills(UpsertReq req, Long agentId) {
        if (CollectionUtils.isEmpty(req.getSkills())) {
            return false;
        }
        boolean changed = false;
        List<AgentSkill> inserts = req.getSkills().stream().filter(p -> p.getId() == null)
                .map(e -> e.toBuilder()
                        .agentId(agentId)
                        .creator(req.getOperator().getOperatorName())
                        .creatorId(req.getOperator().getOperatorId())
                        .modifier(req.getOperator().getOperatorName())
                        .modifierId(req.getOperator().getOperatorId())
                        .build())
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(inserts)) {
            inserts.forEach(e -> Zssert.checkNonNull(e.getSkillId(), "技能不能为空"));
            checkSkillsExist(inserts.stream().map(AgentSkill::getSkillId).collect(Collectors.toSet()));
            // 库中已关联 + 本次请求内重复，都能被 Set.add 拦住
            Set<Long> existSkillIds = agentSkillMapper.selectList(Wrappers.<AgentSkill>lambdaQuery()
                            .eq(AgentSkill::getAgentId, agentId)
                            .last("limit 10000"))
                    .stream().map(AgentSkill::getSkillId).collect(Collectors.toSet());
            inserts.forEach(e -> Zssert.check(existSkillIds.add(e.getSkillId()),
                    ResultCode.INVALID_PARAMS, "技能[{}]已关联", e.getSkillId()));
            agentSkillMapper.insert(inserts);
            changed = true;
            // 技能自身已绑定的工具（skill_tool）一并绑定到该 agent
            changed |= bindSkillTools(req, agentId, inserts.stream()
                    .map(AgentSkill::getSkillId).collect(Collectors.toSet()));
        }

        List<AgentSkill> updates = req.getSkills().stream().filter(p -> p.getId() != null)
                .map(e -> {
                    Zssert.check(e.getAgentId() == null, ResultCode.INVALID_PARAMS, "AgentId不能修改");
                    return e.toBuilder()
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build();
                })
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(updates)) {
            agentSkillMapper.updateById(updates);
            changed = true;
        }
        return changed;
    }

    /**
     * 工具项：无 id 新增、有 id 更新；同一智能体下同一来源+工具名仅一条。
     */
    private boolean upsertTools(UpsertReq req, Long agentId) {
        if (CollectionUtils.isEmpty(req.getTools())) {
            return false;
        }
        boolean changed = false;
        List<AgentTool> inserts = req.getTools().stream().filter(p -> p.getId() == null)
                .map(e -> e.toBuilder()
                        .agentId(agentId)
                        .status(e.getStatus() == null ? EnableEnum.ENABLE : e.getStatus())
                        .creator(req.getOperator().getOperatorName())
                        .creatorId(req.getOperator().getOperatorId())
                        .modifier(req.getOperator().getOperatorName())
                        .modifierId(req.getOperator().getOperatorId())
                        .build())
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(inserts)) {
            inserts.forEach(AgentDslServiceImpl::checkToolShape);
            checkMcpToolsExist(inserts.stream()
                    .filter(e -> e.getType() == AgentTool.Type.MCP)
                    .map(AgentTool::getMcpToolId)
                    .collect(Collectors.toSet()));
            Set<String> existKeys = agentToolMapper.selectList(Wrappers.<AgentTool>lambdaQuery()
                            .eq(AgentTool::getAgentId, agentId)
                            .last("limit 10000"))
                    .stream().map(AgentDslServiceImpl::toolKey).collect(Collectors.toSet());
            inserts.forEach(e -> Zssert.check(existKeys.add(toolKey(e)),
                    ResultCode.INVALID_PARAMS, "工具[{}]已关联", e.getToolName()));
            agentToolMapper.insert(inserts);
            changed = true;
        }

        List<AgentTool> updates = req.getTools().stream().filter(p -> p.getId() != null)
                .map(e -> {
                    Zssert.check(e.getAgentId() == null, ResultCode.INVALID_PARAMS, "AgentId不能修改");
                    return e.toBuilder()
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build();
                })
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(updates)) {
            agentToolMapper.updateById(updates);
            changed = true;
        }
        return changed;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<AgentDslDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> agentIds = records.stream().map(AgentDsl::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedSkills())) {
            Map<Long, List<AgentSkillService.AgentSkillDTO>> skills = agentSkillMapper
                    .selectList(Wrappers.<AgentSkill>lambdaQuery()
                            .in(AgentSkill::getAgentId, agentIds)
                            .last("limit 10000")
                            .orderByAsc(AgentSkill::getPriority)
                            .orderByAsc(AgentSkill::getId))
                    .stream()
                    .map(beanConverter::fromAgentSkill)
                    .collect(Collectors.groupingBy(AgentSkill::getAgentId));
            records.forEach(e -> e.setSkills(skills.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedTools())) {
            Map<Long, List<AgentToolService.AgentToolDTO>> tools = agentToolMapper
                    .selectList(Wrappers.<AgentTool>lambdaQuery()
                            .in(AgentTool::getAgentId, agentIds)
                            .last("limit 10000")
                            .orderByAsc(AgentTool::getPriority)
                            .orderByAsc(AgentTool::getId))
                    .stream()
                    .map(beanConverter::fromAgentTool)
                    .collect(Collectors.groupingBy(AgentTool::getAgentId));
            records.forEach(e -> e.setTools(tools.get(e.getId())));
        }
        if (BooleanUtils.isTrue(req.getNeedKnowledges())) {
            Map<Long, List<AgentKnowledgeService.AgentKnowledgeDTO>> knowledges = agentKnowledgeMapper
                    .selectList(Wrappers.<AgentKnowledge>lambdaQuery()
                            .in(AgentKnowledge::getAgentId, agentIds)
                            .last("limit 10000"))
                    .stream()
                    .map(beanConverter::fromAgentKnowledge)
                    .collect(Collectors.groupingBy(AgentKnowledge::getAgentId));
            records.forEach(e -> e.setKnowledges(knowledges.get(e.getId())));
        }
    }

    /**
     * 将新绑定技能自带的工具（{@code skill_tool}）一并绑定到该 agent（{@code agent_tool}）。
     * <p>
     * 同一 agent 下同一「来源+工具名」仅一条，已存在（含本次显式提交、或已被其它技能绑定）的跳过，保证幂等。
     */
    private boolean bindSkillTools(UpsertReq req, Long agentId, Set<Long> skillIds) {
        if (CollectionUtils.isEmpty(skillIds)) {
            return false;
        }
        List<SkillTool> skillTools = skillToolMapper.selectList(Wrappers.<SkillTool>lambdaQuery()
                .in(SkillTool::getSkillId, skillIds)
                .last("limit 10000"));
        if (CollectionUtils.isEmpty(skillTools)) {
            return false;
        }
        Set<String> existKeys = agentToolMapper.selectList(Wrappers.<AgentTool>lambdaQuery()
                        .eq(AgentTool::getAgentId, agentId)
                        .last("limit 10000"))
                .stream().map(AgentDslServiceImpl::toolKey).collect(Collectors.toSet());
        List<AgentTool> inserts = new ArrayList<>();
        for (SkillTool skillTool : skillTools) {
            AgentTool tool = AgentTool.builder()
                    .agentId(agentId)
                    .type(AgentTool.Type.valueOf(skillTool.getType().name()))
                    .toolName(skillTool.getToolName())
                    .mcpToolId(skillTool.getMcpToolId())
                    .toolId(skillTool.getToolId())
                    .priority(skillTool.getPriority())
                    .status(skillTool.getStatus() == null ? EnableEnum.ENABLE : skillTool.getStatus())
                    .creator(req.getOperator().getOperatorName())
                    .creatorId(req.getOperator().getOperatorId())
                    .modifier(req.getOperator().getOperatorName())
                    .modifierId(req.getOperator().getOperatorId())
                    .build();
            if (existKeys.add(toolKey(tool))) {
                inserts.add(tool);
            }
        }
        if (inserts.isEmpty()) {
            return false;
        }
        inserts.forEach(AgentDslServiceImpl::checkToolShape);
        checkMcpToolsExist(inserts.stream()
                .filter(e -> e.getType() == AgentTool.Type.MCP)
                .map(AgentTool::getMcpToolId)
                .collect(Collectors.toSet()));
        agentToolMapper.insert(inserts);
        return true;
    }

    /**
     * 校验技能存在，避免关联到脏数据。
     */
    private void checkSkillsExist(Set<Long> skillIds) {
        Set<Long> found = skillMapper.selectList(Wrappers.<Skill>lambdaQuery()
                        .in(Skill::getId, skillIds)
                        .last("limit 10000"))
                .stream().map(Skill::getId).collect(Collectors.toSet());
        Set<Long> missing = new HashSet<>(skillIds);
        missing.removeAll(found);
        Zssert.check(missing.isEmpty(), ResultCode.INVALID_PARAMS, "技能不存在：{}", missing);
    }

    /**
     * 校验 MCP 工具存在，避免关联到脏数据。
     */
    private void checkMcpToolsExist(Set<Long> mcpToolIds) {
        if (CollectionUtils.isEmpty(mcpToolIds)) {
            return;
        }
        Set<Long> found = mcpToolMapper.selectList(Wrappers.<McpTool>lambdaQuery()
                        .in(McpTool::getId, mcpToolIds)
                        .last("limit 10000"))
                .stream().map(McpTool::getId).collect(Collectors.toSet());
        Set<Long> missing = new HashSet<>(mcpToolIds);
        missing.removeAll(found);
        Zssert.check(missing.isEmpty(), ResultCode.INVALID_PARAMS, "MCP工具不存在：{}", missing);
    }

    /**
     * 解除知识库关联：传入 {@code disableKnowledges}（{@code agent_knowledge.id}）即删除对应子表记录。
     */
    private boolean removeKnowledges(UpsertReq req, Long agentId) {
        if (CollectionUtils.isEmpty(req.getDisableKnowledges())) {
            return false;
        }
        return agentKnowledgeMapper.delete(Wrappers.<AgentKnowledge>lambdaQuery()
                .eq(AgentKnowledge::getAgentId, agentId)
                .in(AgentKnowledge::getId, req.getDisableKnowledges())) > 0;
    }

    /**
     * 知识库项：无 id 新增、有 id 更新；同一智能体下同一知识库仅一条。
     */
    private boolean upsertKnowledges(UpsertReq req, Long agentId) {
        if (CollectionUtils.isEmpty(req.getKnowledges())) {
            return false;
        }
        boolean changed = false;
        List<AgentKnowledge> inserts = req.getKnowledges().stream().filter(p -> p.getId() == null)
                .map(e -> e.toBuilder()
                        .agentId(agentId)
                        .creator(req.getOperator().getOperatorName())
                        .creatorId(req.getOperator().getOperatorId())
                        .modifier(req.getOperator().getOperatorName())
                        .modifierId(req.getOperator().getOperatorId())
                        .build())
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(inserts)) {
            inserts.forEach(e -> Zssert.checkNonNull(e.getKnowledgeId(), "知识库不能为空"));
            Set<Long> knowledgeIds = inserts.stream().map(AgentKnowledge::getKnowledgeId).collect(Collectors.toSet());
            checkKnowledgesExist(knowledgeIds);
            // 冗余 code 按 knowledgeId 回填，前端无需传
            Map<Long, String> codeMap = knowledgeMapper.selectList(Wrappers.<Knowledge>lambdaQuery()
                            .in(Knowledge::getId, knowledgeIds)
                            .last("limit 10000"))
                    .stream().collect(Collectors.toMap(Knowledge::getId, Knowledge::getCode));
            Set<Long> existKnowledgeIds = agentKnowledgeMapper.selectList(Wrappers.<AgentKnowledge>lambdaQuery()
                            .eq(AgentKnowledge::getAgentId, agentId)
                            .last("limit 10000"))
                    .stream().map(AgentKnowledge::getKnowledgeId).collect(Collectors.toSet());
            inserts.forEach(e -> {
                Zssert.check(existKnowledgeIds.add(e.getKnowledgeId()),
                        ResultCode.INVALID_PARAMS, "知识库[{}]已关联", e.getKnowledgeId());
                e.setKnowledgeCode(codeMap.get(e.getKnowledgeId()));
            });
            agentKnowledgeMapper.insert(inserts);
            changed = true;
        }

        List<AgentKnowledge> updates = req.getKnowledges().stream().filter(p -> p.getId() != null)
                .collect(Collectors.toList());
        for (AgentKnowledge update : updates) {
            Zssert.check(update.getAgentId() == null, ResultCode.INVALID_PARAMS, "AgentId不能修改");
            // 显式 set 检索参数：topK / 相似度阈值允许置空（清空即回落默认），
            // 故不能用 updateById（默认策略会跳过 null 字段，导致无法清空）。
            agentKnowledgeMapper.update(null, Wrappers.<AgentKnowledge>lambdaUpdate()
                    .eq(AgentKnowledge::getId, update.getId())
                    .eq(AgentKnowledge::getAgentId, agentId)
                    .set(AgentKnowledge::getTopK, update.getTopK())
                    .set(AgentKnowledge::getSimilarityThreshold, update.getSimilarityThreshold())
                    .set(AgentKnowledge::getModifier, req.getOperator().getOperatorName())
                    .set(AgentKnowledge::getModifierId, req.getOperator().getOperatorId()));
            changed = true;
        }
        return changed;
    }

    /**
     * 校验知识库存在，避免关联到脏数据。
     */
    private void checkKnowledgesExist(Set<Long> knowledgeIds) {
        Set<Long> found = knowledgeMapper.selectList(Wrappers.<Knowledge>lambdaQuery()
                        .in(Knowledge::getId, knowledgeIds)
                        .last("limit 10000"))
                .stream().map(Knowledge::getId).collect(Collectors.toSet());
        Set<Long> missing = new HashSet<>(knowledgeIds);
        missing.removeAll(found);
        Zssert.check(missing.isEmpty(), ResultCode.INVALID_PARAMS, "知识库不存在：{}", missing);
    }

    /**
     * 工具关联的形状校验（存在性校验另行批量做）。
     */
    static void checkToolShape(AgentTool tool) {
        Zssert.checkNonNull(tool.getType(), "工具来源不能为空");
        Zssert.checkStringNotEmpty(tool.getToolName(), ResultCode.INVALID_PARAMS, "工具名不能为空");
        if (tool.getType() == AgentTool.Type.MCP) {
            Zssert.checkNonNull(tool.getMcpToolId(), "MCP工具id不能为空");
        } else if (tool.getType() == AgentTool.Type.TOOL) {
            Zssert.checkNonNull(tool.getToolId(), "自定义工具id不能为空");
        } else {
            Zssert.check(tool.getMcpToolId() == null && tool.getToolId() == null,
                    ResultCode.INVALID_PARAMS, "INNER工具不能指定MCP/自定义工具id");
        }
    }

    private static String toolKey(AgentTool tool) {
        return tool.getType() + TOOL_KEY_SEPARATOR + tool.getToolName();
    }
}
