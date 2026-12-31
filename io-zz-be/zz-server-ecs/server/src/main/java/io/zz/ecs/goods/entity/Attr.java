package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOption;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 商品属性实体。
 * <p>
 * 属性定义（后续可挂到分类 / SPU / SKU 上）：type 决定录入方式（INPUT 手工录入 / SELECT 单选 / MULTI_SELECT 多选），
 * options 存 SELECT/MULTI_SELECT 的选项（JSON）；scope 表示适用范围（CATEGORY / SPU / SKU）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_attr", autoResultMap = true)
public class Attr extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 属性编码（全局唯一） */
    private String code;

    /** 属性名称（如 颜色、尺寸） */
    private String name;

    /** 录入方式：INPUT / SELECT / MULTI_SELECT */
    private AttrTypeEnum type;

    /** 选项（type 为 SELECT/MULTI_SELECT 时生效，JSON 数组，每项为一个 WebOption{code,name}） */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<WebOption> options;

    /** 适用范围（可多选）：CATEGORY / SPU / SKU（属性后续挂载到的对象），JSON 数组存储 */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<AttrScopeEnum> scopes;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 录入方式枚举（与数据库 type 列值一致，存枚举名）。
     */
    @Getter
    @AllArgsConstructor
    public enum AttrTypeEnum {
        INPUT("手工录入"),
        SELECT("单选"),
        MULTI_SELECT("多选");

        private final String desc;

        public static AttrTypeEnum fromCode(String code) {
            for (AttrTypeEnum e : values()) {
                if (e.name().equalsIgnoreCase(code)) {
                    return e;
                }
            }
            throw ResultCode.INVALID_PARAMS.toException("不支持的属性录入方式[" + code + "]");
        }
    }

    /**
     * 适用范围枚举（与数据库 scope 列值一致，存枚举名）：属性后续可挂载到的对象。
     */
    @Getter
    @AllArgsConstructor
    public enum AttrScopeEnum {
        CATEGORY("分类"),
        SPU("SPU"),
        SKU("SKU");

        private final String desc;

        public static AttrScopeEnum fromCode(String code) {
            for (AttrScopeEnum e : values()) {
                if (e.name().equalsIgnoreCase(code)) {
                    return e;
                }
            }
            throw ResultCode.INVALID_PARAMS.toException("不支持的属性适用范围[" + code + "]");
        }
    }
}
