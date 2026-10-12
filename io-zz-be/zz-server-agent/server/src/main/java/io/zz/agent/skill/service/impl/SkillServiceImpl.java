package io.zz.agent.skill.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.mcp.dao.McpToolMapper;
import io.zz.agent.mcp.entity.McpTool;
import io.zz.agent.skill.dao.SkillMapper;
import io.zz.agent.skill.dao.SkillToolMapper;
import io.zz.agent.skill.entity.Skill;
import io.zz.agent.skill.entity.SkillTool;
import io.zz.agent.skill.service.SkillBeanConverter;
import io.zz.agent.skill.service.SkillService;
import io.zz.agent.skill.service.SkillToolBeanConverter;
import io.zz.agent.skill.service.SkillToolService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SkillServiceImpl extends ServiceImpl<SkillMapper, Skill> implements SkillService {

    private static final String TOOL_KEY_SEPARATOR = "#";

    private final SkillBeanConverter beanConverter;
    private final SkillToolBeanConverter skillToolBeanConverter;
    private final SkillToolMapper skillToolMapper;
    private final McpToolMapper mcpToolMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Skill skill = req.getSkill();
        Zssert.checkNonNull(skill, "技能不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        if (skill.getId() == null) {
            Zssert.checkStringNotEmpty(skill.getName(), ResultCode.INVALID_PARAMS, "技能名称不能为空");
            skill.setCode(UUIDBuilder.generateShortUuid());
            Zssert.check(count(Wrappers.<Skill>lambdaQuery()
                            .eq(Skill::getCode, skill.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "技能编码[{}]已存在", skill.getCode());
            skill.setCreator(req.getOperator().getOperatorName());
            skill.setCreatorId(req.getOperator().getOperatorId());
            skill.setModifier(req.getOperator().getOperatorName());
            skill.setModifierId(req.getOperator().getOperatorId());
            save(skill);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean changed = MybatisPlusHelper.nonNullContent(skill, "id");
            skill.setModifier(req.getOperator().getOperatorName());
            skill.setModifierId(req.getOperator().getOperatorId());
            if (changed) {
                updateById(skill);
            }
        }

        // 先解除显式指定的关联（先删后增，允许同一请求内"解除后再重新绑定"）
        removeTools(req, skill.getId());
        // 工具关联：必须先落主表，skill.getId() 之后才有值
        upsertTools(req, skill.getId());

        SkillDTO upserted = list(ListReq.builder().id(skill.getId()).needTools(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .skill(upserted)
                .build();
    }

    @Override
    public IPage<SkillDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Skill> wrapper = req.toQueryWrapper();
        IPage<Skill> page = page(PageConverter.toMybatis(req, Skill.class), wrapper);
        IPage<SkillDTO> res = page.convert(beanConverter::fromSkill);
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<SkillDTO> list(ListReq req) {
        QueryWrapper<Skill> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<SkillDTO> list = list(wrapper).stream()
                .map(beanConverter::fromSkill)
                .collect(Collectors.toList());
        assemble(list, req);
        return list;
    }

    /**
     * 解除工具关联：传入 {@code disableTools}（{@code skill_tool.id}）即删除对应子表记录。
     * <p>
     * 删除条件带 {@code skill_id}，不属于该技能的 id 会被忽略（不会误删其它技能的关联）。
     */
    private void removeTools(UpsertReq req, Long skillId) {
        if (CollectionUtils.isEmpty(req.getDisableTools())) {
            return;
        }
        skillToolMapper.delete(Wrappers.<SkillTool>lambdaQuery()
                .eq(SkillTool::getSkillId, skillId)
                .in(SkillTool::getId, req.getDisableTools()));
    }

    /**
     * 工具项：无 id 新增、有 id 更新；同一技能下同一来源+工具名仅一条。
     */
    private void upsertTools(UpsertReq req, Long skillId) {
        if (CollectionUtils.isEmpty(req.getTools())) {
            return;
        }
        List<SkillTool> inserts = req.getTools().stream().filter(p -> p.getId() == null)
                .map(e -> e.toBuilder()
                        .skillId(skillId)
                        .status(e.getStatus() == null ? EnableEnum.ENABLE : e.getStatus())
                        .creator(req.getOperator().getOperatorName())
                        .creatorId(req.getOperator().getOperatorId())
                        .modifier(req.getOperator().getOperatorName())
                        .modifierId(req.getOperator().getOperatorId())
                        .build())
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(inserts)) {
            inserts.forEach(SkillServiceImpl::checkToolShape);
            checkMcpToolsExist(inserts.stream()
                    .filter(e -> e.getType() == SkillTool.Type.MCP)
                    .map(SkillTool::getMcpToolId)
                    .collect(Collectors.toSet()));
            Set<String> existKeys = skillToolMapper.selectList(Wrappers.<SkillTool>lambdaQuery()
                            .eq(SkillTool::getSkillId, skillId)
                            .last("limit 10000"))
                    .stream().map(SkillServiceImpl::toolKey).collect(Collectors.toSet());
            inserts.forEach(e -> Zssert.check(existKeys.add(toolKey(e)),
                    ResultCode.INVALID_PARAMS, "工具[{}]已关联", e.getToolName()));
            skillToolMapper.insert(inserts);
        }

        List<SkillTool> updates = req.getTools().stream().filter(p -> p.getId() != null)
                .map(e -> {
                    Zssert.check(e.getSkillId() == null, ResultCode.INVALID_PARAMS, "SkillId不能修改");
                    return e.toBuilder()
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build();
                })
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(updates)) {
            skillToolMapper.updateById(updates);
        }
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<SkillDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedTools())) {
            return;
        }
        Set<Long> skillIds = records.stream().map(Skill::getId).collect(Collectors.toSet());
        Map<Long, List<SkillToolService.SkillToolDTO>> tools = skillToolMapper
                .selectList(Wrappers.<SkillTool>lambdaQuery()
                        .in(SkillTool::getSkillId, skillIds)
                        .last("limit 10000")
                        .orderByAsc(SkillTool::getPriority)
                        .orderByAsc(SkillTool::getId))
                .stream()
                .map(skillToolBeanConverter::fromSkillTool)
                .collect(Collectors.groupingBy(SkillTool::getSkillId));
        records.forEach(e -> e.setTools(tools.get(e.getId())));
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
     * 工具关联的形状校验（存在性校验另行批量做）。
     */
    private static void checkToolShape(SkillTool tool) {
        Zssert.checkNonNull(tool.getType(), "工具来源不能为空");
        Zssert.checkStringNotEmpty(tool.getToolName(), ResultCode.INVALID_PARAMS, "工具名不能为空");
        if (tool.getType() == SkillTool.Type.MCP) {
            Zssert.checkNonNull(tool.getMcpToolId(), "MCP工具id不能为空");
        } else if (tool.getType() == SkillTool.Type.TOOL) {
            Zssert.checkNonNull(tool.getToolId(), "自定义工具id不能为空");
        } else {
            Zssert.check(tool.getMcpToolId() == null && tool.getToolId() == null,
                    ResultCode.INVALID_PARAMS, "INNER工具不能指定MCP/自定义工具id");
        }
    }

    private static String toolKey(SkillTool tool) {
        return tool.getType() + TOOL_KEY_SEPARATOR + tool.getToolName();
    }
}
