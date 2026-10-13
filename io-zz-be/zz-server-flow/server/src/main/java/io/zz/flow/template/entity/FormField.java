package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import io.zz.support.dao.entity.UpsertTenantEntity;

import java.util.Map;

/**
 * 流程表单
 */
public class FormField extends UpsertTenantEntity {

    /**
     * ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long formId;

    private String code;

    private String name;

    private Type type;

    private Map<String, Object> style;

    private enum Type{
        TEXT,
        AMOUNT,
        TEXTAREA,
        PASSWORD,
        SINGLE_SELECTOR,
        MULTI_SELECTOR,
        //其他 如人员选择 部门选择 分隔符， 金额，数字等等
    }
}
