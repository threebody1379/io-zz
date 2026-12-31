package io.zz.support.common.enums;

import io.zz.support.common.web.context.ZzEmployee;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 账号所属业务领域类型：账号通过 refType + refId 关联实际业务主体。
 * 不同领域的账号携带的领域数据（domainData）结构不同，由 dataType 声明对应的强类型。
 */
@Getter
@AllArgsConstructor
public enum DomainType {
    EMPLOYEE("企业内部员工", ZzEmployee.class),
    ;

    private final String desc;
    /**
     * 该领域 domainData 平铺字段对应的强类型对象
     */
    private final Class<?> dataType;
}
