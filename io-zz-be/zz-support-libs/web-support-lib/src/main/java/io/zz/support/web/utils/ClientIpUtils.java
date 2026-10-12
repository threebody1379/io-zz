package io.zz.support.web.utils;

import com.google.common.base.Strings;
import com.google.common.collect.ImmutableList;
import io.zz.support.common.utils.IpUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@UtilityClass
public class ClientIpUtils {
    private static final String UNKNOWN_HEADER_VALUE = "unknown";
    private static final String IP_V4_LOCALHOST = "127.0.0.1";
    private static final String IP_V6_LOCALHOST = "0:0:0:0:0:0:0:1";
    private static final List<String> CLIENT_IP_HEADERS = ImmutableList.of("X-Real-IP", "Cdn-Src-Ip", "X-Forwarded-For",
            "Proxy-Client-IP", "WL-Proxy-Client-IP", "HTTP_CLIENT_IP", "HTTP_X_FORWARDED_FOR");


    /**
     * 获取客户端ip
     *
     * @param request
     * @return
     */
    public String getClientIp(HttpServletRequest request) {
        if (Objects.isNull(request)) {
            return StringUtils.EMPTY;
        }

        Optional<String> clientIpOpt = CLIENT_IP_HEADERS.stream()
                .map(request::getHeader)
                .filter(ip -> !Strings.isNullOrEmpty(ip) && !UNKNOWN_HEADER_VALUE.equalsIgnoreCase(ip))
                .findFirst();
        String ip = clientIpOpt.orElse(StringUtils.EMPTY);

        // 如果是localhost，则使用本机ip
        if (Strings.isNullOrEmpty(ip) || IP_V4_LOCALHOST.equals(ip) || IP_V6_LOCALHOST.equals(ip)) {
            try {
                ip = IpUtils.getLocalIpAddress();
            } catch (Exception e) {
                log.error("get client ip error!", e);
            }
        }
        log.debug("get client ip is:{}", ip);
        return ip;
    }
}
