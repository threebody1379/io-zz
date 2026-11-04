package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 商品品牌实体。
 * <p>
 * 品牌为平级基础数据（非树形）：code 全局唯一且创建后不可变；firstLetter 取名称首字母大写，
 * 便于前端按字母索引检索。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_brand", autoResultMap = true)
public class Brand extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 品牌编码（唯一） */
    private String code;

    /** 品牌名称 */
    private String name;

    /** 品牌Logo URL */
    private String logo;

    /** 品牌首字母（大写 A-Z，便于按字母检索） */
    private String firstLetter;

    /** 品牌描述 */
    private String description;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;
}
