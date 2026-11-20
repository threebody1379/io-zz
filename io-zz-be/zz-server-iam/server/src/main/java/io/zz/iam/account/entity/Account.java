package io.zz.iam.account.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.DomainType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 账户表：仅保存登录凭据与账号状态。
 *
 * <p>账号通过 {@link #domainType} + {@link #domainId} 关联业务主体；目前仅企业内部员工（md_person），
 * 人员基本信息（姓名 / 性别 / 部门 / 岗位）由人员主数据维护。头像属于账号自身资料，保存在本表。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName("iam_account")
public class Account extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 账户名
     */
    private String accountName;

    /**
     * 加密密码
     */
    private String password;

    /**
     * 头像地址（账号资料，由个人中心维护）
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
     * 所属应用ID，一个账户在一个应用下唯一
     */
    private Long appId;

    /**
     * 关联对象领域类型：{@link DomainType#EMPLOYEE} = 企业内部员工；后续可扩展会员中心等外部用户主体
     */
    private DomainType domainType;

    /**
     * 关联对象ID：domainType = EMPLOYEE 时为 md_person.id
     */
    private Long domainId;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;
}
