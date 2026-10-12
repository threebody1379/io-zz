package io.zz.support.web.utils;

import io.zz.support.common.enums.OsEnum;
import lombok.experimental.UtilityClass;
import org.apache.commons.lang3.StringUtils;

import java.util.Locale;

/**
 * User-Agent 解析工具：识别客户端运行平台（OsEnum）。
 * 注意：OsEnum 表达的是「运行平台/发布渠道」，非精确的操作系统版本。
 * 后续若 App 通过请求头显式上报平台，可在此工具增加 header 优先分支。
 */
@UtilityClass
public class UserAgentUtils {

    /**
     * 解析 User-Agent 得到运行平台，UA 为空或无法识别时返回 {@link OsEnum#WEB}。
     * 匹配顺序：鸿蒙 &gt; 微信小程序 &gt; 安卓 &gt; iOS。
     */
    public static OsEnum parseOs(String userAgent) {
        if (StringUtils.isBlank(userAgent)) {
            return OsEnum.WEB;
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("harmonyos")) {
            return OsEnum.HARMONYOS;
        }
        if (ua.contains("miniprogram")) {
            return OsEnum.WX_MINI_PROGRAM;
        }
        if (ua.contains("android")) {
            return OsEnum.ANDROID;
        }
        if (ua.contains("iphone") || ua.contains("ipad") || ua.contains("ipod")) {
            return OsEnum.IOS;
        }
        return OsEnum.WEB;
    }
}
