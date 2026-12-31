package io.zz.infra.mcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.InsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 消息记录：发给某个账户的一条消息实例（站内信收件箱即此表，按 accountId 归属）。
 * <p>
 * 业务内容发送后只读不改（确认状态记录在 {@link McsMsgLog} 的 INBOX 渠道上），唯一例外是
 * {@link Status} 由投递流程（SendMcsMsgHandler）内部回写，故继承 {@link InsertTenantEntity}，
 * 不需要 modifier 四件套。
 * <p>
 * title / content 是发送时按模板 + params 渲染后的快照；params 留档便于追溯与重发。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "mcs_msg", autoResultMap = true)
public class McsMsg extends InsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 来源消息规则（mcs_rule.id），为 null 表示非规则渠道直接投递
     */
    private Long mcsRuleId;

    /**
     * 收件人账户ID
     */
    private Long accountId;

    /**
     * 标题（渲染后快照）
     */
    private String title;

    /**
     * 模板渲染参数（留档）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> params;

    /**
     * 正文（渲染后快照）
     */
    private String content;

    /**
     * 业务分类：如 ANNOUNCE / ORDER / SYSTEM
     */
    private String bizType;

    /**
     * 业务单据号：用于业务幂等/追溯（同一业务可带同一 bizNo）
     */
    private String bizNo;

    /**
     * 投递处理状态：入库为 PENDING（待 SendMcsMsgHandler 异步投递）；
     * SendMcsMsgHandler 对全部启用渠道完成落日志与投递动作后置 DONE，
     * 事件重复消费看到 DONE 直接跳过，避免重复发送。
     */
    private Status status;

    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("待投递"),
        DONE("渠道投递处理完成")
        ;
        private final String desc;
    }

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。
     * mask 从 1L << 0 起递增。后续如需"渠道发送特征"（如同步/异步）在此扩展。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }
}
