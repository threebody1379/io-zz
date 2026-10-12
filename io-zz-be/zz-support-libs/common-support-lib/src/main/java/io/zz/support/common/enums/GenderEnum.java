package io.zz.support.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum GenderEnum {
    FEMALE("女"),
    MALE("男"),
    OTHER("其他"),
    ;
    private final String desc;
}
