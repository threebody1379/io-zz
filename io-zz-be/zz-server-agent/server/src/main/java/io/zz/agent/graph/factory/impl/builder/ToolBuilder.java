package io.zz.agent.graph.factory.impl.builder;

import com.google.common.cache.*;
import io.modelcontextprotocol.client.McpAsyncClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import io.zz.agent.agent.entity.AgentTool;
import io.zz.agent.agent.service.AgentToolService;
import io.zz.agent.mcp.entity.McpServer;
import io.zz.agent.mcp.service.McpServerService;
import io.zz.agent.mcp.service.McpToolService;
import io.zz.agent.mcp.utils.McpClientFactory;
import io.zz.agent.tool.service.ToolService;
import io.zz.support.common.enums.EnableEnum;
import jakarta.annotation.PreDestroy;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.mcp.AsyncMcpToolCallback;
import org.springframework.ai.mcp.SyncMcpToolCallback;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 智能体工具装配：把 {@link AgentToolService.AgentToolDTO} 关联记录转成框架可用的 {@link ToolCallback} 列表。
 * <p>
 * 规则：
 * <ul>
 *     <li>停用（DISABLE）的关联不下发；按 priority 升序排列，越小的越靠前；</li>
 *     <li>INNER：按工具名取容器内已注册的 {@code @Tool} 回调（见 {@link io.zz.agent.tool.ToolCallbackConfig}）；</li>
 *     <li>MCP：按 mcp_tool → mcp_server 装配，client 与工具回调统一走本地缓存
 *     （{@link #syncClientCache} / {@link #asyncClientCache} / {@link #mcpToolCache}，30 分钟过期），
 *     工具定义以服务器 {@code listTools} 的实时结果为准；</li>
 *     <li>单个工具装配失败（服务器不通、工具已下线等）只告警跳过，不阻断整个智能体加载。</li>
 * </ul>
 */
@Slf4j
@Component
public class ToolBuilder {

    /**
     * client / 工具回调的缓存存活时间。
     */
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private final McpToolService mcpToolService;
    private final McpServerService mcpServerService;
    private final ToolCallbackProvider innerToolCallbackProvider;
    private final ToolService toolService;

    /**
     * 缓存移除（过期/失效）回调的执行线程：关闭 client 是阻塞操作，还会连带清理工具回调缓存，
     * 必须脱离装配线程异步执行，避免在其它缓存 load 过程中反向操作缓存。
     */
    private final ExecutorService removalExecutor = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("mcp-cache-removal-", 0).factory());

    private final LoadingCache<Long, Optional<McpAsyncClient>> asyncClientCache =
            clientCache(McpClientFactory::asyncClient, McpAsyncClient::close, McpToolCacheKey.Type.ASYNC);

    private final LoadingCache<Long, Optional<McpSyncClient>> syncClientCache =
            clientCache(McpClientFactory::syncClient, McpSyncClient::close, McpToolCacheKey.Type.SYNC);

    /**
     * MCP 工具回调缓存：key = mcp 工具 id + 同步/异步，装配结果（含 client 复用）整体缓存 30 分钟。
     * <p>
     * 这里没有需要释放的资源（回调不持有可关闭句柄），移除只做可观测性日志；
     * client 被关闭时会由 {@link #invalidateMcpToolCache} 主动清掉对应条目。
     */
    private final LoadingCache<McpToolCacheKey, Optional<ToolCallback>> mcpToolCache = CacheBuilder.newBuilder()
            .expireAfterWrite(CACHE_TTL)
            .removalListener((RemovalNotification<McpToolCacheKey, Optional<ToolCallback>> notification) ->
                    log.info("移除MCP工具回调缓存, key={}, cause={}", notification.getKey(), notification.getCause()))
            .build(new CacheLoader<>() {
                @Override
                public Optional<ToolCallback> load(McpToolCacheKey key) {
                    McpToolService.McpToolDTO mcpTool = findMcpTool(key.getMcpToolId());
                    if (mcpTool == null || mcpTool.getMcpServerId() == null) {
                        log.warn("MCP工具或所属服务器不存在, mcpToolId={}", key.getMcpToolId());
                        return Optional.empty();
                    }
                    if (key.getType() == McpToolCacheKey.Type.ASYNC) {
                        return asyncClientCache.getUnchecked(mcpTool.getMcpServerId())
                                .flatMap(client -> asyncCallback(client, mcpTool.getName()));
                    }
                    return syncClientCache.getUnchecked(mcpTool.getMcpServerId())
                            .flatMap(client -> syncCallback(client, mcpTool.getName()));
                }
            });


    public ToolBuilder(McpToolService mcpToolService,
                       McpServerService mcpServerService,
                       @Qualifier("innerToolCallbackProvider") ToolCallbackProvider innerToolCallbackProvider,
                       ToolService toolService) {
        this.mcpToolService = mcpToolService;
        this.mcpServerService = mcpServerService;
        this.innerToolCallbackProvider = innerToolCallbackProvider;
        this.toolService = toolService;
    }

    @PreDestroy
    void shutdown() {
        removalExecutor.shutdownNow();
    }

    /**
     * MCP client 缓存：key = 服务器 id。
     * <p>
     * 移除（过期/失效）时必须关闭 client，否则每次重建都会漏一个连接；同时清掉该同步/异步类型的
     * 工具回调缓存，避免后续继续下发指向已关闭 client 的回调。
     */
    private <C> LoadingCache<Long, Optional<C>> clientCache(Function<McpServer, C> clientFactory,
                                                            Consumer<C> closer,
                                                            McpToolCacheKey.Type type) {
        return CacheBuilder.newBuilder()
                .expireAfterWrite(CACHE_TTL)
                // 监听器里只做投递，关闭 client 与清理工具缓存都放到移除线程
                .removalListener((RemovalNotification<Long, Optional<C>> notification) ->
                        removalExecutor.execute(() -> closeAndInvalidate(notification, type, closer)))
                .build(CacheLoader.from((Long mcpServerId) -> findMcpServer(mcpServerId).map(clientFactory)));
    }

    private <C> void closeAndInvalidate(RemovalNotification<Long, Optional<C>> notification,
                                        McpToolCacheKey.Type type,
                                        Consumer<C> closer) {
        // 条目可能在 load 完成前就被移除，此时 value 为 null，必须兜住
        Optional<C> client = notification.getValue();
        if (client == null || client.isEmpty()) {
            return;
        }
        closeQuietly(notification.getKey(), type, client.get(), closer);
        invalidateMcpToolCache(type);
    }

    /**
     * 关闭动作不能把移除线程带崩，失败只告警。
     */
    private <C> void closeQuietly(Long mcpServerId, McpToolCacheKey.Type type, C client, Consumer<C> closer) {
        try {
            closer.accept(client);
        } catch (Exception ex) {
            log.warn("关闭MCP客户端失败, mcpServerId={}, type={}", mcpServerId, type, ex);
        }
    }

    /**
     * 清掉指定同步/异步类型的工具回调缓存：对应 client 已关闭，缓存里的回调不能再下发。
     */
    private void invalidateMcpToolCache(McpToolCacheKey.Type type) {
        Set<McpToolCacheKey> stale = mcpToolCache.asMap().keySet().stream()
                .filter(key -> key.getType() == type)
                .collect(Collectors.toSet());
        if (!stale.isEmpty()) {
            log.info("client 已关闭, 清理工具回调缓存, type={}, size={}", type, stale.size());
            mcpToolCache.invalidateAll(stale);
        }
    }

    private Optional<McpServer> findMcpServer(Long mcpServerId) {
        if (mcpServerId == null) {
            return Optional.empty();
        }
        return mcpServerService.list(McpServerService.ListReq.builder()
                        .id(mcpServerId)
                        .build()).stream()
                .findFirst()
                .map(Function.identity());
    }

    public List<ToolCallback> build(List<AgentToolService.AgentToolDTO> tools) {
        List<AgentToolService.AgentToolDTO> enabledTools = enabledTools(tools);
        if (enabledTools.isEmpty()) {
            return List.of();
        }

        Map<String, ToolCallback> innerCallbacks = innerCallbacks();

        List<ToolCallback> callbacks = new ArrayList<>(enabledTools.size());
        for (AgentToolService.AgentToolDTO tool : enabledTools) {
            try {
                ToolCallback callback = switch (tool.getType()) {
                    case INNER -> resolveInnerTool(tool, innerCallbacks);
                    case MCP -> resolveMcpTool(tool);
                    case TOOL -> resolveUserTool(tool);
                };
                if (callback != null) {
                    callbacks.add(callback);
                }
            } catch (Exception ex) {
                log.warn("装配工具失败, agentId={}, type={}, toolName={}",
                        tool.getAgentId(), tool.getType(), tool.getToolName(), ex);
            }
        }
        return callbacks;
    }

    /**
     * 停用的不下发，并按 priority 升序（空值排在最后）。
     */
    private List<AgentToolService.AgentToolDTO> enabledTools(List<AgentToolService.AgentToolDTO> tools) {
        if (CollectionUtils.isEmpty(tools)) {
            return List.of();
        }
        Comparator<AgentToolService.AgentToolDTO> byPriority = Comparator.comparing(
                AgentToolService.AgentToolDTO::getPriority, Comparator.nullsLast(Comparator.naturalOrder()));
        return tools.stream()
                .filter(e -> e.getType() != null && e.getStatus() != EnableEnum.DISABLE)
                .sorted(byPriority)
                .toList();
    }

    /**
     * 本地工具：一次取全量，按工具名索引，避免循环里反复遍历。
     */
    private Map<String, ToolCallback> innerCallbacks() {
        return Arrays.stream(innerToolCallbackProvider.getToolCallbacks())
                .collect(Collectors.toMap(e -> e.getToolDefinition().name(), Function.identity(), (a, b) -> a));
    }

    private ToolCallback resolveInnerTool(AgentTool tool, Map<String, ToolCallback> innerCallbacks) {
        ToolCallback callback = innerCallbacks.get(tool.getToolName());
        if (callback == null) {
            log.warn("内置工具未注册, agentId={}, toolName={}", tool.getAgentId(), tool.getToolName());
        }
        return callback;
    }

    /**
     * 自定义工具（{@code tool} 表）：按 {@code toolId} 经 {@link ToolService} 取出运行期回调。
     * <p>
     * 复用 ToolService 自带缓存；工具不存在/装配失败时抛异常，由外层 try-catch 捕获后仅告警跳过。
     */
    private ToolCallback resolveUserTool(AgentTool tool) {
        if (tool.getToolId() == null) {
            log.warn("自定义工具未关联明细, agentId={}, toolName={}", tool.getAgentId(), tool.getToolName());
            return null;
        }
        return toolService.getTools(Set.of(tool.getToolId()))
                .stream()
                .findFirst()
                .orElse(null);
    }

    /**
     * MCP 工具：回调整块由 {@link #mcpToolCache} 提供，key 里带上同步/异步维度，
     * 同一工具在缓存有效期内只装配一次。
     */
    private ToolCallback resolveMcpTool(AgentTool tool) {
        if (tool.getMcpToolId() == null) {
            log.warn("MCP工具未关联明细, agentId={}, toolName={}", tool.getAgentId(), tool.getToolName());
            return null;
        }
        McpToolCacheKey key = McpToolCacheKey.builder()
                .mcpToolId(tool.getMcpToolId())
                .type(AgentTool.Feature.ASYNC.isEnabled(tool.getFeature())
                        ? McpToolCacheKey.Type.ASYNC
                        : McpToolCacheKey.Type.SYNC)
                .build();
        Optional<ToolCallback> callback = mcpToolCache.getUnchecked(key);
        if (callback.isEmpty()) {
            log.warn("MCP工具不可用, agentId={}, mcpToolId={}", tool.getAgentId(), tool.getMcpToolId());
        }
        return callback.orElse(null);
    }

    /**
     * MCP 工具明细：按 id 单查，结果由缓存兜住（缓存未命中的那一次才查库）。
     */
    private McpToolService.McpToolDTO findMcpTool(Long mcpToolId) {
        return mcpToolService.list(McpToolService.ListReq.builder()
                        .id(mcpToolId)
                        .build()).stream()
                .findFirst()
                .orElse(null);
    }

    /**
     * 同步回调：工具定义以服务器 {@code listTools} 的实时结果为准，服务器没暴露该工具时返回空。
     */
    private static Optional<ToolCallback> syncCallback(McpSyncClient client, String toolName) {
        McpSchema.Tool definition = toolDefinition(client.listTools(), toolName);
        return definition == null ? Optional.empty()
                : Optional.of(SyncMcpToolCallback.builder().mcpClient(client).tool(definition).build());
    }

    /**
     * 异步回调：同 {@link #syncCallback}，握手与后续调用都走异步客户端。
     */
    private static Optional<ToolCallback> asyncCallback(McpAsyncClient client, String toolName) {
        McpSchema.Tool definition = toolDefinition(client.listTools().block(), toolName);
        return definition == null ? Optional.empty()
                : Optional.of(AsyncMcpToolCallback.builder().mcpClient(client).tool(definition).build());
    }

    private static McpSchema.Tool toolDefinition(McpSchema.ListToolsResult result, String toolName) {
        return Optional.ofNullable(result)
                .map(McpSchema.ListToolsResult::tools)
                .orElse(List.of())
                .stream()
                .filter(tool -> toolName.equals(tool.name()))
                .findFirst()
                .orElse(null);
    }


    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    private static class McpToolCacheKey {
        Long mcpToolId;
        Type type;

        public enum Type {
            SYNC,
            ASYNC;
        }
    }
}
