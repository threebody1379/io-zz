package io.zz.wms.core.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 仓库主档（WMS 自有模型，不复用 ECS 的 wms_warehouse）。
 * <p>
 * 租户隔离，code 租户内唯一且创建后不可变，status 启停、不物理删除。
 * 仓库是库位与库存台账的父对象：已有库位或库存的仓库不允许删除或停用，
 * 由服务层校验（本实体只声明数据结构，不承载跨表约束）。
 * version 为乐观锁，更新必须回传列表/详情拿到的值。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "wms_warehouse", autoResultMap = true)
public class Warehouse extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 {@link #SEQNO_SCENE} 取号 */
    public static final String SEQNO_SCENE = "WMS_WAREHOUSE";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 仓库编码：租户内唯一，创建后不可变 */
    private String code;

    /** 仓库名称 */
    private String name;

    /** 仓库类型，未指定默认 SELF；由 web-options 下发 */
    private WarehouseType type;

    /** 省 / 市 / 区县：纯文本展示，不关联 md_region */
    private String province;

    private String city;

    private String district;

    /** 详细地址 */
    private String address;

    /** 联系人 */
    private String contactName;

    /** 联系电话：加密存储，只支持 = / IN 等值检索，不纳入模糊检索 */
    @EncryptField(maskType = MaskType.MOBILE)
    private String contactPhone;

    /** 备注 */
    private String remark;

    private EnableEnum status;

    /** 乐观锁版本号 */
    private Integer version;

    /** 仓库类型：由 web-options 下发，前端只做展示映射，不作为唯一真源 */
    @Getter
    @AllArgsConstructor
    public enum WarehouseType {
        SELF("自有仓"),
        THIRD_PARTY("第三方仓"),
        STORE("门店仓"),
        ;

        private final String desc;
    }
}
