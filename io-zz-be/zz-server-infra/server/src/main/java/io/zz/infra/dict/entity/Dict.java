package io.zz.infra.dict.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 数据字典：定义一组取值（如 用户状态 / 订单类型），具体条目见 {@link DictValue}。
 * <p>
 * 业务侧按 {@code code} 取字典，因此 code 全局唯一。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "dict", autoResultMap = true)
public class Dict extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 字典编码（全局唯一，业务侧按 code 取字典）
     */
    private String code;

    /**
     * 字典名称
     */
    private String name;

    /**
     * 结构类型：列表为平铺取值，树形通过 DictValue.parentId 组织层级
     */
    private Type type;

    /**
     * 启用状态
     */
    private EnableEnum status;

    /**
     * 备注
     */
    private String remark;

    /**
     * 水位, 每次更新了 dictValue该值+1
     */
    private Long watermark;

    @Getter
    @AllArgsConstructor
    public enum Type {
        TREE("树"),
        LIST("列表"),
        ;

        private final String desc;
    }
}
