package io.zz.iam.agreement.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 用户协议签署记录：append-only 日志表，签署后不修改。
 * <p>
 * 从属于 iam_agreement，可见性由父表的 tenant_id 间接隔离，本表不建 tenant_id 列；
 * 纯追加表继承 InsertEntity，不建 modifier* 列。
 * <p>
 * 协议编码/名称/版本不重复存储：一个版本对应 iam_agreement 中一条不可变记录，按 agreementId 关联即可；
 * 签署时间用基类 createTime；accountName 为签署账户名的冗余快照，列表可直接展示且不受账户改名影响。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_agreement_sign_record", autoResultMap = true)
public class AgreementSignRecord extends InsertEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 协议ID（指向 iam_agreement 中具体的版本记录）
     */
    private Long agreementId;

    /**
     * 签署账号ID；不要求登录的协议允许匿名签署，此时为 null
     */
    private Long accountId;

    /**
     * 签署账户名（冗余快照）；匿名签署为空串
     */
    private String accountName;

    private String signIp;

    /**
     * 签署平台：ANDROID / IOS / WEB / API / HARMONYOS / WX_MINI_PROGRAM
     */
    private String signOs;

    private String signVersion;

    /**
     * 设备指纹；匿名签署时作为幂等标识
     */
    private String signFingerprint;
}
