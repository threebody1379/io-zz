package io.zz.infra.shorturl.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 短链记录：单次短链生成结果。完整短链 = {@code shortCodeHost}/{@code shortCode}，
 * 还原后的长链 = {@code originalHost}/{@code path}（host / original 取自关联的 short_url_rule）。
 */
@Data
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "short_url", autoResultMap = true)
public class ShortUrl extends InsertEntity {

    public static final String SHOR_CODE_PATH_PREFIX = "/r";

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 规则编码（关联 short_url_rule.code）
     */
    private String ruleCode;

    /**
     * 原始链接在 original_host 下的路径
     */
    private String path;

    /**
     * 短链码（对外访问路径，唯一）
     */
    private String shortCode;

    /**
     * 访问次数
     */
    private Long accessCount;

    /**
     * 生效时间
     */
    private LocalDateTime openTime;

    /**
     * 失效时间
     */
    private LocalDateTime closeTime;
}
