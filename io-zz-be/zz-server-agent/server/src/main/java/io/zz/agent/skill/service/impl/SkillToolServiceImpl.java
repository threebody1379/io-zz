package io.zz.agent.skill.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.mcp.dao.McpToolMapper;
import io.zz.agent.skill.dao.SkillMapper;
import io.zz.agent.skill.dao.SkillToolMapper;
import io.zz.agent.skill.entity.Skill;
import io.zz.agent.skill.entity.SkillTool;
import io.zz.agent.skill.service.SkillToolBeanConverter;
import io.zz.agent.skill.service.SkillToolService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SkillToolServiceImpl extends ServiceImpl<SkillToolMapper, SkillTool> implements SkillToolService {

    private final SkillToolBeanConverter beanConverter;
    private final SkillMapper skillMapper;
    private final McpToolMapper mcpToolMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        SkillTool tool = req.getTool();
        Zssert.checkNonNull(tool, "技能工具不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(tool.getSkillId(), "技能不能为空");
        Zssert.checkNonNull(skillMapper.selectById(tool.getSkillId()),
                ResultCode.INVALID_PARAMS, "技能不存在");
        if (tool.getType() == SkillTool.Type.MCP) {
            Zssert.checkNonNull(mcpToolMapper.selectById(tool.getMcpToolId()),
                    ResultCode.INVALID_PARAMS, "MCP工具不存在");
        }

        SkillToolDTO exist = Optional.ofNullable(tool.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getSkillId(), tool.getSkillId()),
                    ResultCode.INVALID_PARAMS, "技能不能修改");
            Zssert.check(exist.getType() == tool.getType()
                            && Objects.equals(exist.getToolName(), tool.getToolName()),
                    ResultCode.INVALID_PARAMS, "工具来源与工具名不能修改");
        }

        if (tool.getId() == null) {
            Zssert.check(count(Wrappers.<SkillTool>lambdaQuery()
                            .eq(SkillTool::getSkillId, tool.getSkillId())
                            .eq(SkillTool::getType, tool.getType())
                            .eq(SkillTool::getToolName, tool.getToolName())) == 0,
                    ResultCode.INVALID_PARAMS, "工具[{}]已关联", tool.getToolName());
            if (tool.getStatus() == null) {
                tool.setStatus(EnableEnum.ENABLE);
            }
            tool.setCreator(req.getOperator().getOperatorName());
            tool.setCreatorId(req.getOperator().getOperatorId());
            tool.setModifier(req.getOperator().getOperatorName());
            tool.setModifierId(req.getOperator().getOperatorId());
            save(tool);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(tool, "id");
            tool.setModifier(req.getOperator().getOperatorName());
            tool.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(tool);
            }
        }

        SkillToolDTO upserted = list(ListReq.builder().id(tool.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .tool(upserted)
                .build();
    }

    @Override
    public IPage<SkillToolDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<SkillTool> wrapper = req.toQueryWrapper();
        IPage<SkillTool> page = page(PageConverter.toMybatis(req, SkillTool.class), wrapper);
        return page.convert(beanConverter::fromSkillTool);
    }

    @Override
    public List<SkillToolDTO> list(ListReq req) {
        QueryWrapper<SkillTool> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromSkillTool)
                .collect(Collectors.toList());
    }
}
