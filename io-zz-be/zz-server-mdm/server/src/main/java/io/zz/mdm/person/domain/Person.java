package io.zz.mdm.person.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDate;

/**
 * 人员主数据（租户内统一身份），维护人员基本信息（含头像）。
 * <p>
 * 账号侧通过 iam_account.person_id 关联本表：人员主数据不存 account_id、不创建登录账号；
 * 多组织 / 多岗位以关联表 md_person_org / md_person_post 承载（本域 md_org / md_post），
 * 登录时由 PersonApi 一并返回人员及其组织 / 岗位。
 * <p>
 * 租户隔离，status 启停，不物理删除；code 租户内唯一且创建后不可变。
 * 手机号 / 邮箱 / 证件号为确定性加密列，只支持等值 / IN 查询，不纳入 keyword。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "md_person", autoResultMap = true)
public class Person extends UpsertTenantEntity {

    /** infra 发号器场景码：code 未传时使用 */
    public static final String SEQNO_SCENE = "MD_PERSON";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 人员编码（工号）：租户内唯一，创建后不可变；未传时由发号器按 {@link #SEQNO_SCENE} 生成 */
    private String code;

    /** 姓名 */
    private String name;

    /** 性别，未指定默认 OTHER；由 web-options 下发 */
    private GenderEnum gender;

    /** 出生日期（yyyy-MM-dd） */
    private LocalDate birthday;

    /** 手机号，加密存储 */
    @EncryptField(maskType = MaskType.MOBILE)
    private String mobile;

    /** 邮箱，加密存储 */
    @EncryptField(maskType = MaskType.EMAIL)
    private String email;

    /** 证件类型，未指定默认 ID_CARD；由 web-options 下发 */
    private IdTypeEnum idType;

    /** 证件号码，加密存储 */
    @EncryptField(maskType = MaskType.ID_CARD)
    private String idNo;

    /** 备注 */
    private String remark;

    private EnableEnum status;

    /** 证件类型：由 web-options 下发，前端只做展示映射，不作为唯一真源。 */
    @Getter
    @AllArgsConstructor
    public enum IdTypeEnum {
        ID_CARD("身份证"),
        PASSPORT("护照"),
        OTHER("其他"),
        ;

        private final String desc;
    }
}
