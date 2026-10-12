package io.zz.support.web.config;

import io.jsonwebtoken.security.Keys;
import io.zz.support.web.context.ZzContextInterceptor;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

@Data
@ConfigurationProperties(prefix = "io.zz.support.web")
public class WebProperties {

    private static final List<String> DEFAULT_EXCLUDE_PATH_PATTERNS = List.of("/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**",
            "/v3/api-docs",
            "/error",
            "/doc.html",
            "/webjars/**");

    private ApiLogProperties log = new ApiLogProperties();

    private ContextProperties context = new ContextProperties();

    private ResponseProperties response = new ResponseProperties();

    private OpenApi openApi = new OpenApi();

    @Data
    @NoArgsConstructor
    public static class ApiLogProperties {
        /**
         * 查询相关的路径不记录日志
         */
        private static final List<String> DEFAULT_OPLOG_EXCLUDE_PATH_PATTERNS = List.of("/page", "/list", "/detail", "/web-options", "/tree");

        private boolean consoleEnabled = true;
        private boolean oplogEnabled = true;
        private List<String> oplogExcludePathPatterns;

        public List<String> getOplogExcludePathPatterns() {
            return Optional.ofNullable(oplogExcludePathPatterns)
                    .orElseGet(() -> Stream.concat(DEFAULT_EXCLUDE_PATH_PATTERNS.stream(),
                                    DEFAULT_OPLOG_EXCLUDE_PATH_PATTERNS.stream())
                            .toList());
        }

        private int maxRequestLength = 2048;
        private int maxResponseLength = 2048;
    }

    @Data
    @NoArgsConstructor
    public static class ContextProperties {
        private static SecretKey SECRET_KEY;
        private String secret = "io-zz-web-jwt-secret-key-copyright-at-zengxiaobo";
        private ZzContextInterceptor.HeaderSourceMode headerMode = ZzContextInterceptor.HeaderSourceMode.ALL;
        private List<String> excludePathPatterns;

        public SecretKey getSecretKey() {
            if (SECRET_KEY == null) {
                SECRET_KEY = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
            }
            return SECRET_KEY;
        }

        public List<String> getExcludePathPatterns() {
            return Optional.ofNullable(excludePathPatterns).map(e -> Stream.concat(e.stream(), DEFAULT_EXCLUDE_PATH_PATTERNS.stream()).toList())
                    .orElse(DEFAULT_EXCLUDE_PATH_PATTERNS);
        }
    }

    @Data
    public static class ResponseProperties {
        private Set<String> ignorePackages = Set.of("org.springdoc.");
    }


    @Data
    public static class OpenApi {
        private boolean enabled = true;
        private Set<String> pathsToExclude = Set.of("/error", "/actuator");
    }
}
