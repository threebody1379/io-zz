package io.zz.iam.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.iam.account.entity.profile.WxProfile;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 账号资料表
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_account_profile", autoResultMap = true)
public class AccountProfile extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long accountId;

    private ProfileType profileType;

    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> profileValue;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    @Getter
    @AllArgsConstructor
    public enum ProfileType {
        WEI_XIN("微信", WxProfile.class);


        private final String desc;
        private final Class clazz;
    }
}
