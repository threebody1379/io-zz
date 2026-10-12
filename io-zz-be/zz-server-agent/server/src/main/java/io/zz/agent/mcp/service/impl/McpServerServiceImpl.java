package io.zz.agent.mcp.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.mcp.dao.McpServerMapper;
import io.zz.agent.mcp.dao.McpToolMapper;
import io.zz.agent.mcp.entity.McpServer;
import io.zz.agent.mcp.entity.McpTool;
import io.zz.agent.mcp.event.inner.McpEventCode;
import io.zz.agent.mcp.event.inner.payload.McpServerUpsertedPayload;
import io.zz.agent.mcp.service.McpBeanConverter;
import io.zz.agent.mcp.service.McpServerService;
import io.zz.agent.mcp.service.McpToolService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class McpServerServiceImpl extends ServiceImpl<McpServerMapper, McpServer> implements McpServerService {

    private final EventProducer eventProducer;
    private final McpBeanConverter beanConverter;
    private final McpToolMapper mcpToolMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        McpServer server = req.getServer();
        Zssert.checkNonNull(server, "MCP服务器不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        McpServerDTO exist = Optional.ofNullable(server.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (server.getId() == null) {
            // 编码由服务端生成，不对外暴露（唯一性由 mcp_server_code 唯一键兜底）
            server.setCode(UUIDBuilder.generateShortUuid());
            Zssert.checkStringNotEmpty(server.getName(), ResultCode.INVALID_PARAMS, "服务器名称不能为空");
            Zssert.checkNonNull(server.getType(), "类型不能为空");
            if (server.getStatus() == null) {
                server.setStatus(EnableEnum.ENABLE);
            }
            if (server.getHealthStatus() == null) {
                server.setHealthStatus(McpServer.HealthStatus.UNKNOWN);
            }
            server.setCreator(req.getOperator().getOperatorName());
            server.setCreatorId(req.getOperator().getOperatorId());
            server.setModifier(req.getOperator().getOperatorName());
            server.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(server);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(server, "id");
            server.setModifier(req.getOperator().getOperatorName());
            server.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(server);
        }

        // 工具项：无 id 新增、有 id 更新（同一服务器下同一类型+名称仅一条）
        if (!CollectionUtils.isEmpty(req.getTools())) {
            Long serverId = server.getId();
            List<McpTool> inserts = req.getTools().stream().filter(p -> p.getId() == null)
                    .map(e -> e.toBuilder()
                            .mcpServerId(serverId)
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build())
                    .collect(Collectors.toList());

            for (McpTool insert : inserts) {
                Zssert.checkNonNull(insert.getType(), "能力类型不能为空");
                Zssert.checkStringNotEmpty(insert.getName(), ResultCode.INVALID_PARAMS, "能力名不能为空");
                Zssert.check(mcpToolMapper.selectCount(Wrappers.<McpTool>lambdaQuery()
                                .eq(McpTool::getMcpServerId, serverId)
                                .eq(McpTool::getType, insert.getType())
                                .eq(McpTool::getName, insert.getName())) == 0,
                        ResultCode.INVALID_PARAMS, "服务器[{}]下能力[{}]已存在", serverId, insert.getName());
            }
            if (!CollectionUtils.isEmpty(inserts)) {
                mcpToolMapper.insert(inserts);
                isChanged = true;
            }

            List<McpTool> updates = req.getTools().stream().filter(p -> p.getId() != null)
                    .map(e -> {
                        Zssert.check(e.getMcpServerId() == null, ResultCode.INVALID_PARAMS, "McpServerId不能修改");
                        return e.toBuilder()
                                .modifier(req.getOperator().getOperatorName())
                                .modifierId(req.getOperator().getOperatorId())
                                .build();
                    })
                    .collect(Collectors.toList());

            if (!CollectionUtils.isEmpty(updates)) {
                mcpToolMapper.updateById(updates);
                isChanged = true;
            }
        }

        McpServerDTO upserted = list(ListReq.builder().id(server.getId()).needTools(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(McpEventCode.MCP_SERVER_UPSERTED,
                    McpServerUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .server(upserted)
                .build();
    }

    @Override
    public IPage<McpServerDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<McpServer> wrapper = req.toQueryWrapper();
        IPage<McpServer> page = page(PageConverter.toMybatis(req, McpServer.class), wrapper);

        IPage<McpServerDTO> res = page.convert(beanConverter::fromMcpServer);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<McpServerDTO> list(ListReq req) {
        QueryWrapper<McpServer> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<McpServerDTO> list = list(wrapper).stream()
                .map(beanConverter::fromMcpServer)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<McpServerDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (!BooleanUtils.isTrue(req.getNeedTools())) {
            return;
        }
        Set<Long> serverIds = records.stream().map(McpServer::getId).collect(Collectors.toSet());
        Map<Long, List<McpToolService.McpToolDTO>> tools = mcpToolMapper
                .selectList(Wrappers.<McpTool>lambdaQuery()
                        .in(McpTool::getMcpServerId, serverIds)
                        .last("limit 10000")
                        .orderByAsc(McpTool::getId))
                .stream()
                .map(beanConverter::fromMcpTool)
                .collect(Collectors.groupingBy(McpTool::getMcpServerId));
        records.forEach(e -> e.setTools(tools.get(e.getId())));
    }
}
