package io.zz.agent.agent.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.agent.dao.AgentDslMapper;
import io.zz.agent.agent.dao.AgentToolMapper;
import io.zz.agent.agent.entity.AgentTool;
import io.zz.agent.agent.service.AgentBeanConverter;
import io.zz.agent.agent.service.AgentToolService;
import io.zz.agent.mcp.dao.McpToolMapper;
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
public class AgentToolServiceImpl extends ServiceImpl<AgentToolMapper, AgentTool> implements AgentToolService {

    private final AgentBeanConverter beanConverter;
    private final AgentDslMapper agentMapper;
    private final McpToolMapper mcpToolMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        AgentTool tool = req.getTool();
        Zssert.checkNonNull(tool, "智能体工具不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(tool.getAgentId(), "智能体不能为空");
        Zssert.checkNonNull(agentMapper.selectById(tool.getAgentId()),
                ResultCode.INVALID_PARAMS, "智能体不存在");
        AgentDslServiceImpl.checkToolShape(tool);
        if (tool.getType() == AgentTool.Type.MCP) {
            Zssert.checkNonNull(mcpToolMapper.selectById(tool.getMcpToolId()),
                    ResultCode.INVALID_PARAMS, "MCP工具不存在");
        }

        AgentToolDTO exist = Optional.ofNullable(tool.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getAgentId(), tool.getAgentId()),
                    ResultCode.INVALID_PARAMS, "智能体不能修改");
            Zssert.check(exist.getType() == tool.getType()
                            && Objects.equals(exist.getToolName(), tool.getToolName()),
                    ResultCode.INVALID_PARAMS, "工具来源与工具名不能修改");
        }

        boolean isChanged;
        if (tool.getId() == null) {
            Zssert.check(count(Wrappers.<AgentTool>lambdaQuery()
                            .eq(AgentTool::getAgentId, tool.getAgentId())
                            .eq(AgentTool::getType, tool.getType())
                            .eq(AgentTool::getToolName, tool.getToolName())) == 0,
                    ResultCode.INVALID_PARAMS, "工具[{}]已关联", tool.getToolName());
            if (tool.getStatus() == null) {
                tool.setStatus(EnableEnum.ENABLE);
            }
            tool.setCreator(req.getOperator().getOperatorName());
            tool.setCreatorId(req.getOperator().getOperatorId());
            tool.setModifier(req.getOperator().getOperatorName());
            tool.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(tool);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(tool, "id");
            tool.setModifier(req.getOperator().getOperatorName());
            tool.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(tool);
        }

        AgentToolDTO upserted = list(ListReq.builder().id(tool.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 变更事件已移除：保留 isChanged 标记结构，不再发送消息
        }
        return UpsertDTO.builder()
                .tool(upserted)
                .build();
    }

    @Override
    public IPage<AgentToolDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<AgentTool> wrapper = req.toQueryWrapper();
        IPage<AgentTool> page = page(PageConverter.toMybatis(req, AgentTool.class), wrapper);
        return page.convert(beanConverter::fromAgentTool);
    }

    @Override
    public List<AgentToolDTO> list(ListReq req) {
        QueryWrapper<AgentTool> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromAgentTool)
                .collect(Collectors.toList());
    }
}
