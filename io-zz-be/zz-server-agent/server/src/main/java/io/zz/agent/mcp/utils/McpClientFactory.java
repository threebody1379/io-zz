package io.zz.agent.mcp.utils;

import io.modelcontextprotocol.client.McpAsyncClient;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.client.transport.customizer.McpAsyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.zz.agent.mcp.entity.McpServer;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 按 {@link McpServer} 落库配置构建 MCP 客户端：
 * <ul>
 *     <li>{@link McpServer.Type#SSE}：{@link HttpClientSseClientTransport}</li>
 *     <li>{@link McpServer.Type#STREAMABLE_HTTP}：{@link HttpClientStreamableHttpTransport}</li>
 *     <li>{@link McpServer.Type#STDIO}：本地进程 {@link StdioClientTransport}</li>
 * </ul>
 * <p>
 * 约定：
 * <ul>
 *     <li>构建时完成 initialize 握手：未握手的客户端调用 listTools / callTool 会直接失败；</li>
 *     <li>客户端与服务器一一对应，构建方负责复用与关闭（构建一次即复用，不要在循环里重复建）；</li>
 *     <li>火山/阿里等服务要求 Bearer 鉴权，token 常拼在 url 的 query 上，这里统一转成请求头。</li>
 * </ul>
 */
@Slf4j
public final class McpClientFactory {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration INITIALIZATION_TIMEOUT = Duration.ofSeconds(30);

    private static final String DEFAULT_SSE_ENDPOINT = "/sse";
    private static final String DEFAULT_HTTP_ENDPOINT = "/mcp";

    /**
     * 唯一走请求头的 query 参数，其余 query 参数（如高德的 key）原样保留在 endpoint 上。
     */
    private static final String TOKEN_PARAM = "token";

    private McpClientFactory() {
    }

    /**
     * 构建并初始化同步客户端。
     */
    public static McpSyncClient syncClient(McpServer server) {
        McpSyncClient client = McpClient.sync(buildTransport(server))
                .requestTimeout(REQUEST_TIMEOUT)
                .initializationTimeout(INITIALIZATION_TIMEOUT)
                .build();
        try {
            client.initialize();
        } catch (Exception e) {
            // 握手失败时底层连接可能已经建起来了，必须关掉，否则每次重试都会漏一个连接
            closeQuietly(server, client::close);
            throw e;
        }
        return client;
    }

    /**
     * 构建并初始化异步客户端（握手是阻塞等待完成的）。
     */
    public static McpAsyncClient asyncClient(McpServer server) {
        McpAsyncClient client = McpClient.async(buildTransport(server))
                .requestTimeout(REQUEST_TIMEOUT)
                .initializationTimeout(INITIALIZATION_TIMEOUT)
                .build();
        try {
            client.initialize().block();
        } catch (Exception e) {
            closeQuietly(server, client::close);
            throw e;
        }
        return client;
    }

    /**
     * 按传输方式构建传输层，只建连接不做握手。
     */
    public static McpClientTransport buildTransport(McpServer server) {
        Zssert.checkNonNull(server, "MCP服务器不能为空");
        Zssert.checkNonNull(server.getType(), "MCP服务器传输方式不能为空");
        return switch (server.getType()) {
            case SSE -> buildSseTransport(server);
            case STREAMABLE_HTTP -> buildStreamableHttpTransport(server);
            case STDIO -> buildStdioTransport(server);
        };
    }

    private static void closeQuietly(McpServer server, Runnable close) {
        try {
            close.run();
        } catch (Exception e) {
            log.warn("关闭MCP客户端失败, serverId={}", server.getId(), e);
        }
    }

    private static McpClientTransport buildStdioTransport(McpServer server) {
        Zssert.checkStringNotEmpty(server.getCommand(), "STDIO类型的MCP服务器启动命令不能为空");
        List<String> args = StringUtils.isBlank(server.getArgs())
                ? List.of()
                : JsonUtil.toObjectList(server.getArgs(), String.class);
        return new StdioClientTransport(ServerParameters.builder(server.getCommand())
                .args(args)
                .build(), McpJsonMapper.getDefault());
    }

    private static McpClientTransport buildStreamableHttpTransport(McpServer server) {
        UriComponents components = UriComponentsBuilder.fromUriString(server.getUrl()).build();
        McpSyncHttpClientRequestCustomizer authCustomizer = authCustomizer(components);
        McpAsyncHttpClientRequestCustomizer asyncAuthCustomizer =
                McpAsyncHttpClientRequestCustomizer.fromSync(authCustomizer);

        return HttpClientStreamableHttpTransport.builder(baseUrl(components))
                .endpoint(resolveEndpoint(components, DEFAULT_HTTP_ENDPOINT))
                .connectTimeout(CONNECT_TIMEOUT)
                .httpRequestCustomizer(authCustomizer)
                .asyncHttpRequestCustomizer(asyncAuthCustomizer)
                .build();
    }

    private static McpClientTransport buildSseTransport(McpServer server) {
        UriComponents components = UriComponentsBuilder.fromUriString(server.getUrl()).build();
        McpSyncHttpClientRequestCustomizer authCustomizer = authCustomizer(components);
        McpAsyncHttpClientRequestCustomizer asyncAuthCustomizer =
                McpAsyncHttpClientRequestCustomizer.fromSync(authCustomizer);

        return HttpClientSseClientTransport.builder(baseUrl(components))
                .sseEndpoint(resolveEndpoint(components, DEFAULT_SSE_ENDPOINT))
                .connectTimeout(CONNECT_TIMEOUT)
                .httpRequestCustomizer(authCustomizer)
                .asyncHttpRequestCustomizer(asyncAuthCustomizer)
                .build();
    }

    /**
     * 拼基础地址（scheme://host[:port]）：不能只传 host，否则 transport 无法识别协议。
     * query 不能带在 baseUrl 上——SDK 内部 {@code baseUri.resolve(endpoint)} 会把 query 丢掉。
     */
    private static String baseUrl(UriComponents components) {
        StringBuilder base = new StringBuilder()
                .append(components.getScheme()).append("://").append(components.getHost());
        if (components.getPort() > 0) {
            base.append(':').append(components.getPort());
        }
        return base.toString();
    }

    /**
     * 端点：地址已带路径则去掉开头的 "/" 作为相对路径（如 {@code mcp}），否则用默认值；
     * 并把 {@link #TOKEN_PARAM} 之外的全部 query 参数原样带上。
     * <p>
     * 例如 {@code https://mcp.amap.com/mcp?key=xxx} 的 endpoint 为 {@code mcp?key=xxx}；
     * SDK 内部用 {@code baseUri.resolve(endpoint)} 拼装，相对路径形式更稳妥。
     */
    private static String resolveEndpoint(UriComponents components, String defaultEndpoint) {
        String path = StringUtils.stripStart(
                StringUtils.defaultIfBlank(components.getPath(), defaultEndpoint), "/");
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(path);
        components.getQueryParams().forEach((name, values) -> {
            if (!TOKEN_PARAM.equals(name)) {
                values.forEach(value -> builder.queryParam(name, value));
            }
        });
        String query = builder.build().getQuery();
        return StringUtils.isBlank(query) ? path : path + "?" + query;
    }

    /**
     * 火山/阿里等 MCP 服务要求 Bearer 鉴权：token 常拼在 url 的 query 上，必须转成请求头。
     */
    private static McpSyncHttpClientRequestCustomizer authCustomizer(UriComponents components) {
        String token = Optional.ofNullable(components.getQueryParams().getFirst(TOKEN_PARAM)).orElse(null);
        return (builder, method, uri, body, context) -> {
            if (StringUtils.isNotBlank(token)) {
                builder.header("Authorization", "Bearer " + token);
            }
        };
    }
}
