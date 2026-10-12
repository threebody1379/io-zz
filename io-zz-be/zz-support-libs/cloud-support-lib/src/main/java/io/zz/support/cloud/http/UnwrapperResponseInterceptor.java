package io.zz.support.cloud.http;

import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.resp.ApiResp;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * 内部服务统一响应（{@link ApiResp}）解包拦截器。
 * <p>
 * 服务端所有接口返回值都会被 {@code ResponseWrapperAdvice} 包成 {@code {code, msg, data}}，
 * 而 {@code @HttpExchange} 契约里声明的是业务类型（如 {@code SendResp}），
 * 这里把 {@code data} 取出来再交给 {@code RestClient} 反序列化，业务代码拿到的就是纯净的业务对象。
 * <p>
 * 规则：
 * <ul>
 *     <li>命中信封且 code 为成功码 → 用 {@code data}（为 null 时给空 body）替换响应体；</li>
 *     <li>命中信封且 code 为失败码 → 抛 {@link BusinessException}，带上远端错误码与错误信息，
 *         避免"远端报错了但调用方拿到空对象"的静默失败；</li>
 *     <li>不是信封（第三方地址、非 JSON 响应）→ 原样返回。</li>
 * </ul>
 */
@Slf4j
public class UnwrapperResponseInterceptor implements ClientHttpRequestInterceptor {

    private static final String FIELD_CODE = "code";
    private static final String FIELD_MSG = "msg";
    private static final String FIELD_DATA = "data";

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
        ClientHttpResponse response = execution.execute(request, body);
        return new BufferedClientHttpResponse(response, unwrap(response));
    }

    private static byte[] unwrap(ClientHttpResponse response) throws IOException {
        byte[] original = response.getBody().readAllBytes();
        JsonNode node = JsonUtil.readTree(original);
        if (!isApiResp(node)) {
            return original;
        }
        String code = node.path(FIELD_CODE).asString();
        if (!ApiResp.SUCCESS_CODE.equals(code)) {
            String msg = node.path(FIELD_MSG).asString("");
            log.error("内部服务调用失败, code: {}, msg: {}", code, msg);
            throw new BusinessException(code, msg);
        }
        JsonNode data = node.path(FIELD_DATA);
        if (data.isNull() || data.isMissingNode()) {
            return new byte[0];
        }
        return JsonUtil.toBytes(data);
    }

    /**
     * 信封识别：JSON 对象 & 含字符串 code & 含 data 或 msg & 字段不超过 3 个
     */
    private static boolean isApiResp(JsonNode node) {
        if (node == null || !node.isObject()) {
            return false;
        }
        if (!node.has(FIELD_CODE) || !node.path(FIELD_CODE).isTextual()) {
            return false;
        }
        if (!node.has(FIELD_DATA) && !node.has(FIELD_MSG)) {
            return false;
        }
        return node.size() <= 3;
    }

    /**
     * 响应体只能读一次，解包后用新字节重建响应。
     */
    private record BufferedClientHttpResponse(ClientHttpResponse delegate, byte[] body) implements ClientHttpResponse {

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return delegate.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            HttpHeaders headers = new HttpHeaders();
            headers.putAll(delegate.getHeaders());
            headers.setContentLength(body.length);
            return headers;
        }

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(body);
        }

        @Override
        public void close() {
            delegate.close();
        }
    }
}
