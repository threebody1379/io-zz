package io.zz.infra.shorturl.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 短链规则：定义某一 host 下的短链生成策略（短链域名 / 原始域名 / 有效期 / 访问上限 / 启停）。
 * 短链记录（short_url）通过 {@code ruleCode} 关联本表 {@code code}。
 */
@Data
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "short_url_rule", autoResultMap = true)
public class ShortUrlRule extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 规则编码（唯一，短链生成时按规则匹配）
     */
    private String code;

    private String name;

    /**
     * 原始域名（被缩短的长链 host）
     */
    private String originalHost;

    /**
     * 短链域名（对外访问的 host）
     */
    private String shortCodeHost;

    /**
     * 失效秒数（0 表示永久有效）
     */
    private Long expireSec;

    /**
     * 最大访问次数（0 表示不限）
     */
    private Integer maxAccessLimit;

    /**
     * 启用状态
     */
    private EnableEnum status;
}
