package io.zz.support.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum EnableEnum {
    ENABLE("启用"),

    DISABLE("禁用");

    private final String desc;
}
