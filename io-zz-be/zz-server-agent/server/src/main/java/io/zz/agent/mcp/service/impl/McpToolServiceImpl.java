package io.zz.agent.mcp.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.mcp.dao.McpServerMapper;
import io.zz.agent.mcp.dao.McpToolMapper;
import io.zz.agent.mcp.entity.McpTool;
import io.zz.agent.mcp.event.inner.McpEventCode;
import io.zz.agent.mcp.event.inner.payload.McpToolUpsertedPayload;
import io.zz.agent.mcp.service.McpBeanConverter;
import io.zz.agent.mcp.service.McpToolService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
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
public class McpToolServiceImpl extends ServiceImpl<McpToolMapper, McpTool> implements McpToolService {

    private final EventProducer eventProducer;
    private final McpBeanConverter beanConverter;
    private final McpServerMapper mcpServerMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        McpTool tool = req.getTool();
        Zssert.checkNonNull(tool, "工具不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(tool.getMcpServerId(), "MCP服务器不能为空");
        Zssert.checkNonNull(mcpServerMapper.selectById(tool.getMcpServerId()),
                ResultCode.INVALID_PARAMS, "MCP服务器不存在");

        McpToolDTO exist = Optional.ofNullable(tool.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getMcpServerId(), tool.getMcpServerId()),
                    ResultCode.INVALID_PARAMS, "MCP服务器不能修改");
        }

        boolean isChanged;
        if (tool.getId() == null) {
            Zssert.checkNonNull(tool.getType(), "能力类型不能为空");
            Zssert.checkStringNotEmpty(tool.getName(), ResultCode.INVALID_PARAMS, "能力名不能为空");
            Zssert.check(count(Wrappers.<McpTool>lambdaQuery()
                            .eq(McpTool::getMcpServerId, tool.getMcpServerId())
                            .eq(McpTool::getType, tool.getType())
                            .eq(McpTool::getName, tool.getName())) == 0,
                    ResultCode.INVALID_PARAMS, "该服务器下能力[{}]已存在", tool.getName());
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

        McpToolDTO upserted = list(ListReq.builder().id(tool.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(McpEventCode.MCP_TOOL_UPSERTED,
                    McpToolUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .tool(upserted)
                .build();
    }

    @Override
    public IPage<McpToolDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<McpTool> wrapper = req.toQueryWrapper();
        IPage<McpTool> page = page(PageConverter.toMybatis(req, McpTool.class), wrapper);
        return page.convert(beanConverter::fromMcpTool);
    }

    @Override
    public List<McpToolDTO> list(ListReq req) {
        QueryWrapper<McpTool> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromMcpTool)
                .collect(Collectors.toList());
    }
}
