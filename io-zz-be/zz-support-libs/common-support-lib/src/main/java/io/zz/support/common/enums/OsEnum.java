package io.zz.support.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 操作系统/运行平台枚举（App 发布的渠道）
 */
@Getter
@AllArgsConstructor
public enum OsEnum {
    ANDROID("安卓"),
    IOS("iOS"),
    WEB("Web"),
    API("服务端"),
    OPEN_API("开放平台"),
    HARMONYOS("鸿蒙"),
    WX_MINI_PROGRAM("微信小程序"),
    ;

    private final String desc;
}
