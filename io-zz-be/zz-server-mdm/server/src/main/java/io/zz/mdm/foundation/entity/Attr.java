package io.zz.mdm.foundation.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * MDM 通用扩展属性定义：物料 / SKU 属性（md_attr），按 type 隔离；属性全局可用，不绑定分类。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_attr", autoResultMap = true)
public class Attr extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 属性编码：租户内唯一，未传时由发号器生成 */
    private String code;

    private String name;

    /** 属性域：物料 / SKU，决定发号场景与隔离口径 */
    private AttrType type;

    /** 录入方式：SELECT / MULTI_SELECT 用 options 承载候选项 */
    private ValueType valueType;

    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Option> options;

    private Integer priority;

    private EnableEnum status;

    /** 派生读：是否必填（feature 位表达） */
    public Boolean getIsRequired() {
        return Feature.REQUIRED.isEnabled(getFeature());
    }

    /**
     * 特性位：0/1 语义统一走基类 feature，不堆 boolean 字段。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        REQUIRED(1L << 0, "必填"),
        ;

        private final long mask;
        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum AttrType {
        MATERIAL("物料属性", "MD_MATERIAL_ATTR"),
        SKU("SKU属性", "MD_SKU_ATTR"),
        ;

        private final String desc;
        private final String seqnoScene;
    }

    @Getter
    @AllArgsConstructor
    public enum ValueType {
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
