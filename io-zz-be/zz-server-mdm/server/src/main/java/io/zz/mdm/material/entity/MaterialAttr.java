package io.zz.mdm.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 物料扩展属性定义：适用范围由 md_material_category_attr 表达，本表不存 category_id。
 * 未被任何分类绑定 = 全局可用；绑定后只在该分类及子树生效。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_material_attr", autoResultMap = true)
public class MaterialAttr extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_MATERIAL_ATTR";

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;

    private String name;

    private AttrTypeEnum type;

    /** SELECT / MULTI_SELECT 候选项，JSON 数组 */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Option> options;

    private Integer priority;

    private EnableEnum status;

    /** 派生读：适用范围内是否必填（feature 位表达，分类绑定可覆盖） */
    public Boolean getIsRequired() {
        return Feature.REQUIRED.isEnabled(getFeature());
    }

    /**
     * 特性位：0/1 语义统一走基类 feature，不堆 boolean 字段。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        REQUIRED(1L << 0, "必填"),
        ;

        private final long mask;
        private final String desc;
    }

    /** 扩展属性录入方式：SELECT / MULTI_SELECT 用 options 承载候选项。 */
    @Getter
    @AllArgsConstructor
    public enum AttrTypeEnum {
        INPUT("文本"),
        SELECT("单选"),
        MULTI_SELECT("多选"),
        NUMBER("数值"),
        DATE("日期"),
        ;

        private final String desc;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Option {
        private String value;
        private String label;
    }
}
