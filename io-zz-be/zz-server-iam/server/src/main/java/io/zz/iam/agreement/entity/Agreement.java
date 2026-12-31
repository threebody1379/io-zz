package io.zz.iam.agreement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Set;

/**
 * 用户协议：一个版本一条记录。
 * <p>
 * 协议内容一旦发布不应被覆盖，否则历史签署记录无法对应当时展示的文本；
 * 因此升级协议时新增一条同 code 的新版本记录，并把旧版本停用。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_agreement", autoResultMap = true)
public class Agreement extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 协议编码：同一类协议的多版本共用，如 USER / PRIVACY
     */
    private String code;

    /**
     * 协议名称
     */
    private String name;

    /**
     * 协议内容（富文本 HTML）
     */
    private String content;

    /**
     * 协议版本，如 1.0.0
     */
    private String version;

    /**
     * 适用场景；为空表示所有场景通用
     */
    private Scene scene;

    /**
     * 适用应用ID列表（iam_app.id）；为空 / 空数组表示适用于该租户下全部应用
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Set<Long> appIds;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 适用场景：决定协议在哪些页面 / 流程里展示。
     * scene 为 null 表示全场景通用；新增场景直接扩展枚举值即可。
     */
    @Getter
    @AllArgsConstructor
    public enum Scene {
        LOGIN("登录"),
        REGISTER("注册"),
        ;

        private final String desc;
    }

    /**
     * 特性位：不要用 boolean 堆字段，统一用基类的 feature + BitMask 枚举。
     * mask 从 {@code 1L << 0} 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        /**
         * 登录后必须签署才能继续使用
         */
        FORCE_SIGN(1L << 0, "强制签署"),
        /**
         * 要求登录：未开启时允许匿名查看 / 签署（登录页、注册页场景）
         */
        REQUIRE_LOGIN(1L << 1, "要求登录"),
        ;

        private final long mask;
        private final String desc;
    }
}
