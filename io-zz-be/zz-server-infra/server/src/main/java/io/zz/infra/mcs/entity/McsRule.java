package io.zz.infra.mcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.infra.mcs.provider.McsSenderProvider;
import io.zz.infra.mcs.provider.inbox.InboxProvider;
import io.zz.infra.mcs.provider.sms.SmsProvider;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 消息规则：消息模板 + 各渠道开关配置，是发送消息的依据（业务方按 code 触发发送）。
 * <p>
 * 与公告一样不带 orgId（消息是跨部门、按收件人 accountId 投递的），避免被 org 数据权限插件接管。
 * 渠道配置（{@link #items}）以 JSON 数组整存整取，配置量小（每种推送类型一行），不拆子表。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "mcs_rule", autoResultMap = true)
public class McsRule extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 规则编码：业务唯一标识，发送消息时按 code 定位规则（如 ORDER_SHIPPED）
     */
    private String code;

    /**
     * 规则名称（管理端展示用）
     */
    private String name;

    /**
     * 消息标题模板，支持 ${param} 占位（发送时用 StringSubstitutor + params 渲染）
     */
    private String title;

    /**
     * 消息内容模板，支持 ${param} 占位（发送时用 StringSubstitutor + params 渲染）
     */
    private String templateContent;

    /**
     * 渠道配置：每种推送类型一行（渠道 + 渠道侧规则码 + 渠道开关）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<RuleItem> items;

    /**
     * 规则总开关：DISABLE 时禁止按此规则发送
     */
    private EnableEnum status;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RuleItem {
        /**
         * 推送渠道
         */
        PushType pushType;
        /**
         * 渠道侧规则码：如短信模板编码、飞书消息场景码；站内信可空
         */
        String ruleCode;
        /**
         * 渠道开关
         */
        EnableEnum status;
    }

    @Getter
    @AllArgsConstructor
    public enum PushType {
        SMS("短信", SmsProvider.class),
        INBOX("站内信", InboxProvider.class),
        ;

        private final String desc;
        private final Class<? extends McsSenderProvider> provider;
    }

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L << 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }
}
