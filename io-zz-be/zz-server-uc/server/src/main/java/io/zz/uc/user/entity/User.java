package io.zz.uc.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Set;

/**
 * 用户表
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "uc_user", autoResultMap = true)
public class User extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 用户名
     */
    private String username;
    /**
     * 加密密码
     */
    private String password;
    /**
     * 昵称
     */
    private String nickName;
    /**
     * 性别
     */
    private GenderEnum gender;
    /**
     * 头像
     */
    private String avatar;
    /**
     * 邮箱（加密存储：写库自动加密、查询自动解密，支持 = / IN 等值检索，不支持模糊匹配）
     */
    @EncryptField(maskType = MaskType.EMAIL)
    private String email;

    /**
     * 手机号（加密存储：写库自动加密、查询自动解密，支持 = / IN 等值检索，不支持模糊匹配）
     */
    @EncryptField(maskType = MaskType.MOBILE)
    private String phone;

    /**
     * 所属应用ID，一个用户在一个应用下唯一
     */
    private Long appId;

    /**
     * 最后活跃的orgId
     */
    private Long orgId;

    /**
     * 岗位编码集合（主数据 md_post.code；存量不迁移、已清空）
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Set<String> postCodes;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;
}
