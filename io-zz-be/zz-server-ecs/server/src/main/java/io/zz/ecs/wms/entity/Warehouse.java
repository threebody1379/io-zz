package io.zz.ecs.wms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 仓库主数据实体。
 * <p>
 * 库存按仓库维度记录（wms_inventory.warehouse_id 关联本表），code 唯一且创建后不可变；
 * type 区分仓库类型（SELF 自有 / THIRD_PARTY 第三方 / STORE 门店仓）；
 * 地址与联系人便于履约与展示。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_warehouse", autoResultMap = true)
public class Warehouse extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 仓库编码（唯一） */
    private String code;

    /** 仓库名称 */
    private String name;

    /** 仓库类型：SELF 自有 / THIRD_PARTY 第三方 / STORE 门店仓 */
    private String type;

    /** 省份 */
    private String province;

    /** 城市 */
    private String city;

    /** 区/县 */
    private String district;

    /** 详细地址 */
    private String address;

    /** 联系人 */
    private String contactName;

    /** 联系电话 */
    private String contactPhone;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;
}
