package io.zz.support.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum TreeDirectionEnum {
    DESCENDANTS("子孙"),
    ASCENDANT("祖宗"),
    ;
    private final String desc;
}
