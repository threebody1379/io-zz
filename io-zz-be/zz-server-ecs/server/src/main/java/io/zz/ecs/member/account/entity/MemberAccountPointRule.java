package io.zz.ecs.member.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.ecs.member.account.entity.config.CheckinRuleConfig;
import io.zz.ecs.member.account.entity.config.ConsumptionRuleConfig;
import io.zz.ecs.member.account.entity.config.DeductRuleConfig;
import io.zz.ecs.member.account.entity.config.IPointRuleConfig;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 会员积分获取/消耗规则（挂在积分账户下）。
 * 规则参数随 type 而异，全部放在 config JSON 列中（见 {@link #config}），
 * 新增配置项只加配置类字段，不需要改表结构。
 * direction 表示积分流向：EARN-获得 / CONSUME-消耗，与 type 一一对应（见 {@link Type#getDirection()}）。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member_account_point_rule", autoResultMap = true)
public class MemberAccountPointRule extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 规则编码（唯一，新增时由后端自动生成，不允许修改） */
    private String code;

    /** 规则名称 */
    private String name;

    /** 积分方向：EARN-获得 / CONSUME-消耗 */
    private Direction direction;

    /** 规则类型：CONSUMPTION-消费 / CHECKIN-签到 / DEDUCT-抵扣 */
    private Type type;

    /** 规则说明 */
    private String description;

    /**
     * 规则配置：随 {@link #type} 而异的参数（各类型的私有参数都放这里，避免主表字段膨胀）。
     * 结构由 {@link Type#getConfigClass()} 决定，入库前按类型校验。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /** 状态 */
    private EnableEnum status;

    /** 积分流向。 */
    @Getter
    @AllArgsConstructor
    public enum Direction {
        EARN("获得"),
        CONSUME("消耗"),
        ;
        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Type {
        CONSUMPTION("消费", Direction.EARN, ConsumptionRuleConfig.class),
        CHECKIN("签到", Direction.EARN, CheckinRuleConfig.class),
        DEDUCT("抵扣", Direction.CONSUME, DeductRuleConfig.class),
        ;
        private final String desc;
        /** 该类型固定的积分流向 */
        private final Direction direction;
        /** 该类型对应的配置类，用于 config JSON 的反序列化与校验 */
        private final Class<? extends IPointRuleConfig> configClass;

        /**
         * 配置字段元数据（反射配置类生成），供前端按类型动态渲染配置表单。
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
}
