package io.zz.agent.mcp.event.inner.handler;

import com.google.common.collect.Streams;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import io.zz.agent.mcp.entity.McpServer;
import io.zz.agent.mcp.entity.McpTool;
import io.zz.agent.mcp.event.inner.McpEventCode;
import io.zz.agent.mcp.event.inner.payload.McpServerUpsertedPayload;
import io.zz.agent.mcp.service.McpServerService;
import io.zz.agent.mcp.service.McpToolService;
import io.zz.agent.mcp.utils.McpClientFactory;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * MCP 服务器新增时，用 MCP 标准协议拉取 tools / prompts / resources 并自动落库。
 * <p>
 * 支持的传输：{@link McpServer.Type#SSE} / {@link McpServer.Type#STREAMABLE_HTTP}，
 * 传输层统一由 {@link McpClientFactory} 构建。STDIO 是本地进程，不自动同步。
 * <p>
 * 说明：
 * <ul>
 *     <li>工具统一走 {@link McpToolService#upsert} 落库，按 (mcp_server_id, type, name) 幂等，重复投递不会产生脏数据；</li>
 *     <li>本 handler 在事件线程里同步执行网络调用，单个服务器最长约 60s；</li>
 *     <li>失败只记日志，不抛异常（避免事件重试风暴）。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InitMcpToolsHandler {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration INITIALIZATION_TIMEOUT = Duration.ofSeconds(30);

    private static final int MAX_DESC_LENGTH = 500;

    /**
     * 仅 HTTP 型服务器能自动同步能力；STDIO 是本地进程，需要先有实例才能取能力。
     */
    private static final Set<McpServer.Type> SYNC_ABLE_TYPES =
            EnumSet.of(McpServer.Type.SSE, McpServer.Type.STREAMABLE_HTTP);

    private final EventConsumer eventConsumer;
    private final McpToolService mcpToolService;
    private final McpServerService mcpServerService;

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(McpEventCode.MCP_SERVER_UPSERTED, this::onEvent,
                "onEvent@InitMcpToolsHandler");
        log.info("mcp event handler registered, eventCode={}, handler=onEvent@InitMcpToolsHandler",
                McpEventCode.MCP_SERVER_UPSERTED.getEventName());
    }

    public void onEvent(Event event, EventConsumer.Context context) {
        McpServerUpsertedPayload payload = event.normalize(McpServerUpsertedPayload.class);
        McpServerService.McpServerDTO server = payload.getNewValue();
        if (server == null || server.getId() == null) {
            return;
        }
        // 仅新增触发（健康状态回写等更新事件跳过），且只处理支持的传输类型
        if (payload.getOldValue() != null || !SYNC_ABLE_TYPES.contains(server.getType())) {
            log.debug("mcp tools init skipped, serverId={}, type={}", server.getId(), server.getType());
            return;
        }
        initTools(server);
    }

    /**
     * 连接 MCP 服务器，同步 tools / prompts / resources。
     *
     * @param server MCP 服务器
     */
    public void initTools(McpServer server) {
        McpSyncClient syncClient = null;
        try {
            syncClient = McpClient.sync(McpClientFactory.buildTransport(server))
                    .requestTimeout(REQUEST_TIMEOUT)
                    .initializationTimeout(INITIALIZATION_TIMEOUT)
                    .build();
            syncClient.initialize();

            List<McpTool> tools = buildTools(server, syncClient);

            // 工具作为子表随主表一起提交（新增/更新由 Service 内部按 id 判定），并回写同步结果
            mcpServerService.upsert(McpServerService.UpsertReq.builder()
                    .server(McpServer.builder()
                            .id(server.getId())
                            .healthStatus(McpServer.HealthStatus.ONLINE)
                            .heartbeatTime(LocalDateTime.now())
                            .toolsCount(tools.size())
                            .build())
                    .tools(tools)
                    .scene("MCP初始化同步能力")
                    .operator(WebOperator.SYS)
                    .build());
            log.info("mcp tools init success, serverId={}, type={}, size={}",
                    server.getId(), server.getType(), tools.size());

        } catch (Exception ex) {
            log.error("init tools failed, server = {}", JsonUtil.toJsonString(server), ex);
            updateSyncFailed(server);
        } finally {
            if (syncClient != null) {
                try {
                    syncClient.close();
                } catch (Exception e) {
                    log.warn("mcp client close failed", e);
                }
            }
        }
    }

    /**
     * 同步失败：只回写健康状态与心跳时间，不抛异常（避免事件重试风暴）。
     */
    private void updateSyncFailed(McpServer server) {
        try {
            mcpServerService.upsert(McpServerService.UpsertReq.builder()
                    .server(McpServer.builder()
                            .id(server.getId())
                            .healthStatus(McpServer.HealthStatus.OFFLINE)
                            .heartbeatTime(LocalDateTime.now())
                            .build())
                    .scene("MCP初始化失败")
                    .operator(WebOperator.SYS)
                    .build());
        } catch (Exception e) {
            log.warn("update mcp server health status failed, serverId={}", server.getId(), e);
        }
    }

    /**
     * 拉取 tools / prompts / resources，与库中已有记录按 (type, name) 匹配后决定新增还是更新。
     */
    @SuppressWarnings("unchecked")
    private List<McpTool> buildTools(McpServer mcpServer, McpSyncClient syncClient) {
        Map<McpTool.Type, Map<String, McpToolService.McpToolDTO>> exists = mcpToolService.list(
                        McpToolService.ListReq.builder()
                                .mcpServerId(mcpServer.getId())
                                .limitSize(10000)
                                .build())
                .stream()
                .collect(Collectors.groupingBy(McpTool::getType,
                        Collectors.toMap(McpToolService.McpToolDTO::getName, Function.identity(), (a, b) -> a)));

        List<McpTool> tools = Optional.ofNullable(syncClient.listTools())
                .map(McpSchema.ListToolsResult::tools)
                .orElse(List.of())
                .stream()
                .map(e -> {
                    McpToolService.McpToolDTO old = exists.getOrDefault(McpTool.Type.TOOLS, Map.of()).get(e.name());
                    // 不设置 mcpServerId：新增由 Service 回填，更新项携带外键会被"McpServerId不能修改"拒绝
                    McpTool tool = McpTool.builder()
                            .id(old == null ? null : old.getId())
                            .type(McpTool.Type.TOOLS)
                            .name(e.name())
                            .title(e.title())
                            .description(StringUtils.left(e.description(), MAX_DESC_LENGTH))
                            // mcp sdk 0.17.x 的 inputSchema 是 JsonSchema 对象，落库统一转 Map
                            .inputSchema(e.inputSchema() == null
                                    ? null
                                    : JsonUtil.toMap(JsonUtil.toJsonString(e.inputSchema())))
                            .outputSchema(e.outputSchema())
                            .meta(e.meta())
                            .annotations(e.annotations() == null
                                    ? null
                                    : JsonUtil.toMap(JsonUtil.toJsonString(e.annotations())))
                            .build();
                    return tool;
                })
                .toList();
        List<McpTool> prompts = List.of();
        try {
            prompts = Optional.ofNullable(syncClient.listPrompts())
                    .map(McpSchema.ListPromptsResult::prompts)
                    .orElse(List.of())
                    .stream()
                    .map(e -> {
                        McpToolService.McpToolDTO old = exists.getOrDefault(McpTool.Type.PROMPT, Map.of()).get(e.name());
                        McpTool tool = McpTool.builder()
                                .id(old == null ? null : old.getId())
                                .type(McpTool.Type.PROMPT)
                                .name(e.name())
                                .title(e.title())
                                .description(StringUtils.left(e.description(), MAX_DESC_LENGTH))
                                .arguments(e.arguments() == null
                                        ? null
                                        : JsonUtil.toObjectList(JsonUtil.toJsonString(e.arguments()), Map.class)
                                        .stream()
                                        .map(arg -> (Map<String, Object>) arg)
                                        .toList())
                                .build();
                        return tool;
                    })
                    .toList();
        } catch (Exception ex) {
            log.warn("get mcp prompt failed: {}", mcpServer.getUrl(), ex);
            //ignore 可能没有 prompt
        }
        List<McpTool> resources = List.of();
        try {
            resources = Optional.ofNullable(syncClient.listResources())
                    .map(McpSchema.ListResourcesResult::resources)
                    .orElse(List.of())
                    .stream()
                    .map(e -> {
                        McpToolService.McpToolDTO old = exists.getOrDefault(McpTool.Type.RESOURCES, Map.of()).get(e.name());
                        McpTool tool = McpTool.builder()
                                .id(old == null ? null : old.getId())
                                .type(McpTool.Type.RESOURCES)
                                .name(e.name())
                                .title(e.title())
                                .description(StringUtils.left(e.description(), MAX_DESC_LENGTH))
                                .url(e.uri())
                                .build();
                        return tool;
                    })
                    .toList();
        } catch (Exception ex) {
            log.warn("get mcp resource failed: {}", mcpServer.getUrl(), ex);
            //ignore 可能没有 prompt
        }


        return Streams.concat(tools.stream(), prompts.stream(), resources.stream()).toList();
    }
}
