package io.zz.ecs.goods.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 商品 SPU（标准产品单元）实体。
 * <p>
 * SPU 承载分类 / 品牌 / 基础信息，一个 SPU 下挂多个 SKU（按销售属性组合）。
 * 分类 / 品牌名称冗余存储，便于列表展示与过滤；编码唯一且创建后不可变。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "goods_spu", autoResultMap = true)
public class Spu extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** SPU编码（唯一，新增可留空由后端生成） */
    private String code;

    /** SPU名称（商品标题） */
    private String name;

    /** 所属分类ID */
    private Long categoryId;

    /** 所属分类名称（冗余，便于展示/过滤） */
    private String categoryName;

    /** 所属品牌ID */
    private Long brandId;

    /** 所属品牌名称（冗余） */
    private String brandName;

    /** 商品主图URL */
    private String image;

    /** 商品描述 */
    private String description;

    /** 图文详情（富文本 HTML，商品详情页展示） */
    private String detail;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;
}
