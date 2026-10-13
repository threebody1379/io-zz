package io.zz.flow.template.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 流程表单
 */
public class Form extends UpsertTenantEntity {

    /**
     * 部门ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;

    private String name;

    private Integer version;

    private Status status;


    public enum Status {
        DRAFT,
        ENABLED,
        DISABLED,
    }


    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }

}
