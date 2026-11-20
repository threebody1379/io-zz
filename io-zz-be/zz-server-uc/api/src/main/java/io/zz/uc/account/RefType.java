package io.zz.uc.account;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 账号关联对象类型：账号通过 refType + refId 关联实际业务主体。
 * <p>
 * 目前仅主数据人员（md_person）；后续可扩展会员中心等外部用户主体。
 */
@Getter
@AllArgsConstructor
public enum RefType {
    MDM_PERSON("主数据人员"),
    ;

    private final String desc;
}
