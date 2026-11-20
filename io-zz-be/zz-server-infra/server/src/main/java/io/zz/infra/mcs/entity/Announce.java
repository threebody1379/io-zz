package io.zz.infra.mcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 公告。
 * <p>
 * 注意：公告是跨部门共享数据，本表<b>不要</b>出现 orgId 字段（列名 org_id）——org 数据权限插件
 * 会把它识别为受控表并注入 org_id 行级过滤，导致非发布部门的人查不到公告。
 * 可见范围一律由 {@link #scope} + {@link #scopeIds} 声明，C 端按登录账户过滤。
 * <p>
 * 阅读情况记录在 {@link AnnounceViewLog}，本表不冗余阅读数。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "announce", autoResultMap = true)
public class Announce extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 业务分类
     */
    private String bizType;

    private String title;

    private String content;

    private Status status;
    /**
     * 发布时间：首次发布时写入，撤销不清除
     */
    private LocalDateTime publishTime;

    /**
     * 过期时间
     */
    private LocalDateTime expireTime;

    /**
     * 排序值，越小越靠前（置顶设为 0）
     */
    private Integer priority;

    /**
     * 可见范围：ALL 全体 / ORG 指定部门 / ACCOUNT 指定账户
     */
    private Scope scope;

    /**
     * 可见范围对应的 id 集合：ORG 时为部门 id，ACCOUNT 时为账户 id
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Set<Long> scopeIds;


    @Getter
    @AllArgsConstructor
    public enum Status {
        DRAFT("草稿"),
        PUBLISHED("已发布"),
        CANCELLED("已撤销");
        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Scope {
        ALL("全体"),
        ORG("指定部门"),
        ACCOUNT("指定账户");
        private final String desc;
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
