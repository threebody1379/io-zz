package io.zz.member.core.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDate;
import java.util.List;

/**
 * 会员（客户）主表实体。
 * 积分与余额已下沉到会员账户（member_account，积分账户/余额账户），本表不再直接持有金额字段。
 * 会员标签不建关联表：tags 直接以 JSON 存储多个自由文本标签。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "member", autoResultMap = true)
public class Member extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 昵称 */
    private String nickname;

    /** 手机号（加密存储） */
    @EncryptField
    private String phone;

    /** 关联的用户账号ID（iam 侧用户，0 表示未关联） */
    private Long userId;

    /** 生日 */
    private LocalDate birthday;

    /** 会员标签（JSON 存储的自由文本列表，如 ["VIP","活跃"]，全量替换） */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<String> tags;

    /** 注册来源 */
    private Source source;

    /** 状态：ENABLE / DISABLE */
    private String status;

    /** 所属组织ID（冗余，便于数据隔离与展示） */
    private Long orgId;

    /** 所属组织名称 */
    private String orgName;

    /** 会员分类ID（member_category.id，可空） */
    private Long categoryId;

    /** 会员注册来源。 */
    @Getter
    @AllArgsConstructor
    public enum Source {
        WECHAT("微信小程序"),
        APP("APP"),
        H5("H5"),
        WEB("网页"),
        ADMIN("后台录入"),
        ;
        private final String desc;
    }
}
