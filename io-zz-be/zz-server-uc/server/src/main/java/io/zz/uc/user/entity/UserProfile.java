package io.zz.uc.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.uc.user.entity.profile.FeishuProfile;
import io.zz.uc.user.entity.profile.WxProfile;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Map;

/**
 * 用户资料表
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "uc_user_profile", autoResultMap = true)
public class UserProfile extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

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
        WEI_XIN("微信", WxProfile.class),
        FEI_SHU("飞书", FeishuProfile.class);


        private final String desc;
        private final Class clazz;
    }
}
