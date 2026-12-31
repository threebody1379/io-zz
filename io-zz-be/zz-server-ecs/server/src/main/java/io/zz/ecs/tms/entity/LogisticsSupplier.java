package io.zz.ecs.tms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.ecs.tms.entity.config.ILogisticsProviderConfig;
import io.zz.ecs.tms.entity.config.MockConfig;
import io.zz.ecs.tms.entity.config.SfConfig;
import io.zz.ecs.tms.provider.LogisticsProvider;
import io.zz.ecs.tms.provider.impl.mock.MockLogisticsProvider;
import io.zz.ecs.tms.provider.impl.sf.SfLogisticsProvider;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 物流供应商（承运商）档案：需要租户隔离，表为 {@code tms_supplier}。
 * <p>
 * 以 {@code id} 为唯一标识、{@code type} 为路由键（同类型可配置多份档案，按 priority / id 取首条）；
 * 展示与检索统一用 {@code type} + {@code description}。物流单只存 {@code supplier_id}，
 * 类型与接入参数按 ID 回查本档案，不在单据上留快照。
 * 接入凭据放在 {@code ext} JSON 列，结构由 {@link Type#getConfigClass()} 决定。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tms_supplier", autoResultMap = true)
public class LogisticsSupplier extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 承运商类型，见 {@link Type}；同时决定接入参数类与适配器实现类 */
    private Type type;

    /** 供应商说明 */
    private String description;

    /** 显示顺序（升序） */
    private Integer priority;

    /** 状态：ENABLE / DISABLE */
    private EnableEnum status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 按承运商类型把 {@code ext} JSON 解析成对应的接入参数对象（结构见 {@link Type#getConfigClass()}）。
     *
     * @return 接入参数对象；ext 或 type 为空时返回 null
     */
    public ILogisticsProviderConfig typedConfig() {
        if (getExt() == null || type == null) {
            return null;
        }
        try {
            return JsonUtil.convert(getExt(), type.getConfigClass());
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("物流供应商接入参数格式错误");
        }
    }

    /**
     * 承运商类型：新增渠道时补枚举项 + 参数类 + 适配器实现类，无需改表结构与路由代码。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        SF("顺丰速运", SfConfig.class, SfLogisticsProvider.class),
        MOCK("模拟承运商（本地联调）", MockConfig.class, MockLogisticsProvider.class),
        ;

        private final String desc;
        /** 该类型对应的接入参数类，用于 ext JSON 的反序列化与校验 */
        private final Class<? extends ILogisticsProviderConfig> configClass;
        /** 该类型对应的适配器实现类（Spring Bean，按 class 从容器获取） */
        private final Class<? extends LogisticsProvider> providerClass;
    }
}
