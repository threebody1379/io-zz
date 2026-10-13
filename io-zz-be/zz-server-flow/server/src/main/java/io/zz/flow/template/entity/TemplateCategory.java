package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;

/**
 * 流程分类
 */
public class TemplateCategory extends UpsertTenantEntity {

    /**
     * 部门ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 部门编码
     */
    private String code;

    /**
     * 部门名称
     */
    private String name;
    /**
     * 上级部门
     */
    private Long parentId;
    /**
     * id路径 分号: 分割
     */
    private String idPath;

    /**
     * 显示顺序
     */
    private Integer priority;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;
}
