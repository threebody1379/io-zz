package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 流程分类（树形）
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "flow_template_category")
public class TemplateCategory extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 分类编码（租户内唯一）
     */
    private String code;

    /**
     * 分类名称
     */
    private String name;

    /**
     * 上级分类，根节点为 null
     */
    private Long parentId;

    /**
     * id路径 分号: 分割，便于按层级查询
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
