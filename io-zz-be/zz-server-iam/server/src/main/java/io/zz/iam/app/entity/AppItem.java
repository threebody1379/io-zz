package io.zz.iam.app.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.OsEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 应用发布项：同一应用不同平台（OS）的配置与版本
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_app_item", autoResultMap = true)
public class AppItem extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属应用ID（iam_app.id）
     */
    private Long appId;

    /**
     * 平台/操作系统
     */
    private OsEnum os;

    /**
     * 平台配置（如下载地址、包名、签名等，键值对形式）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /**
     * 最新版本
     */
    private String latestVersion;

    /**
     * 最小可用版本（低于此版本强制升级）
     */
    private String minSupportedVersion;

    private EnableEnum status;
}
