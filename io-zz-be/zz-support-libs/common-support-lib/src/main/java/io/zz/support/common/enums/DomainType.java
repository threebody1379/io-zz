package io.zz.support.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 账号所属业务领域类型：账号通过 refType + refId 关联实际业务主体。
 */
@Getter
@AllArgsConstructor
public enum DomainType {
    MDM_PERSON("主数据人员"),
    ;

    private final String desc;
}
