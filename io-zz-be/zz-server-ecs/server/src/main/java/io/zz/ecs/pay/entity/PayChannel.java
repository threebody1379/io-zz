package io.zz.ecs.pay.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.ecs.pay.entity.config.AlipayChannelConfig;
import io.zz.ecs.pay.entity.config.CashChannelConfig;
import io.zz.ecs.pay.entity.config.IPayChannelConfig;
import io.zz.ecs.pay.entity.config.MockChannelConfig;
import io.zz.ecs.pay.entity.config.UnionPayChannelConfig;
import io.zz.ecs.pay.entity.config.WechatChannelConfig;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 支付渠道配置：一条记录代表「某渠道在某个支付场景下的一套可用参数」，
 * 业务方下单时按 {@link #code} 指定渠道；线下场景可再绑定一台终端（{@link #terminalNo}），
 * 建单只传终端号即可反查渠道，使「终端 → 主扫 / 被扫」在配置层确定。
 * <p>
 * 渠道参数随 {@link #type} 而异，全部放在 config JSON 列（见 {@link #config}），
 * 新增渠道只加配置类与枚举项，不需要改表结构。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "pay_channel", autoResultMap = true)
public class PayChannel extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 渠道编码（业务唯一，下单时按此选择渠道，如 wxpay-mini） */
    private String code;

    /** 渠道名称 */
    private String name;

    /** 渠道类型决定渠道参数结构（见 {@link Type#getConfigClass()}） */
    private Type type;

    /** 支付场景 */
    private Scene scene;

    /**
     * 绑定的收银终端号（可选，线下场景使用）：一条渠道配置对应一台终端，
     * 由 {@link Scene} 决定该终端是主扫（NATIVE）还是被扫（MICRO_PAY）。
     * <p>
     * 业务方建单时可只传 terminalNo，由服务端反查渠道；
     * 真实渠道报文中的终端参数（微信 device_info / 支付宝 terminal_id）也取自本字段。
     * 为空表示不限定终端，仅能按渠道编码使用。
     */
    private String terminalNo;

    /** 渠道说明 */
    private String description;

    /**
     * 渠道参数：结构由 {@link Type#getConfigClass()} 决定，入库前按类型校验。
     * 不同渠道的私有参数都放这里，避免主表字段膨胀。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /** 状态 */
    private EnableEnum status;

    /** 优先级（数值越大越优先，同优先级按 id 倒序） */
    private Integer priority;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /**
     * 按渠道类型把 config JSON 解析成对应的参数对象。
     *
     * @return 渠道参数对象；config 或 type 为空时返回 null
     */
    public IPayChannelConfig typedConfig() {
        if (config == null || type == null) {
            return null;
        }
        return JsonUtil.convert(config, type.getConfigClass());
    }

    /**
     * 渠道类型。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        WECHAT("微信支付", WechatChannelConfig.class),
        ALIPAY("支付宝", AlipayChannelConfig.class),
        UNIONPAY("银联支付", UnionPayChannelConfig.class),
        MOCK("模拟支付（本地联调）", MockChannelConfig.class),
        CASH("现金支付（门店现结）", CashChannelConfig.class),
        ;

        private final String desc;
        /** 该类型对应的参数类，用于 config JSON 的反序列化与校验 */
        private final Class<? extends IPayChannelConfig> configClass;

        /**
         * 参数字段元数据（反射参数类生成），供前端按类型动态渲染参数表单。
         */
        public List<Map<String, Object>> getConfigFields() {
            List<Map<String, Object>> fields = new ArrayList<>();
            Class<?> clazz = configClass;
            while (clazz != null && clazz != Object.class) {
                for (Field field : clazz.getDeclaredFields()) {
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("name", field.getName());
                    meta.put("type", field.getType().getSimpleName());
                    if (field.getType().isEnum()) {
                        meta.put("values", Arrays.stream(field.getType().getEnumConstants())
                                .map(Object::toString).toList());
                    }
                    fields.add(meta);
                }
                clazz = clazz.getSuperclass();
            }
            return fields;
        }
    }

    /**
     * 支付场景。
     */
    @Getter
    @AllArgsConstructor
    public enum Scene {
        JSAPI("公众号支付"),
        MINI("小程序支付"),
        APP("APP支付"),
        H5("手机网站支付"),
        NATIVE("主扫-扫码支付"),
        MICRO_PAY("被扫-付款码支付"),
        CASH("现金收款"),
        ;
        private final String desc;
    }

    /**
     * 特性位。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        SANDBOX(1L << 0, "沙箱环境"),
        ;
        private final long mask;
        private final String desc;
    }
}
