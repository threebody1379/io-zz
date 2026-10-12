package io.zz.support.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum OrderEnum {
    DESC("倒序"),
    ASC("升序");
    private final String desc;
}
