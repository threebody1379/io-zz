package io.zz.support.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum DataScopeEnum {
    ALL("所有数据", 10),
    ORG("本部门数据", 20),
    ORG_AND_CHILD("本部门及子部门数据", 30),
    CUSTOM("自定义数据", 40),
    SELF("仅本人数据", 50);

    private final String desc;
    private final Integer priority;
}
