package io.zz.infra.mcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 消息推送日志：一条消息 × 一种渠道一行，记录该渠道的推送/确认状态。
 * <p>
 * 只写不改（状态流转用 updateById 覆盖），继承 {@link InsertTenantEntity}。
 * 冗余 mcsRuleId / accountId：规则或收件人信息变化后日志仍可独立追溯；站内信"未读数"
 * 可按 accountId + pushType + status 直接统计，避免回查 mcs_msg。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "mcs_msg_log", autoResultMap = true)
public class McsMsgLog extends InsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属消息（mcs_msg.id）
     */
    private Long mcsMsgId;

    /**
     * 来源消息规则（快照冗余）
     */
    private Long mcsRuleId;

    /**
     * 收件人账户ID（快照冗余）
     */
    private Long accountId;

    /**
     * 推送渠道
     */
    private McsRule.PushType pushType;

    /**
     * 实际推送成功时间：站内信入库即置位，外部渠道由渠道侧回写
     */
    private LocalDateTime pushTime;

    /**
     * 渠道状态
     */
    private Status status;

    /**
     * 确认时间：INBOX 渠道为用户已读确认时间，外部渠道为渠道回执确认时间
     */
    private LocalDateTime confirmTime;

    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("待推送"),
        PUSHED("已发送"),
        CONFIRMED("已确认"),
        FAILED("已失败")
        ;
        private final String desc;
    }
}
