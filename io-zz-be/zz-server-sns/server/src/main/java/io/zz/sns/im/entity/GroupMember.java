package io.zz.sns.im.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/** 群成员关系；退群为软删（QUIT），重新入群复用原记录并清除禁言。 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_group_member", autoResultMap = true)
public class GroupMember extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属群 ID */
    private Long groupId;
    /** 成员账号（IAM account_id） */
    private Long accountId;
    /** 最近一次入群时间 */
    private LocalDateTime joinTime;
    /** 成员状态，退群后不再展示群会话 */
    private Status status;
    /** 成员禁言到期时间，null 或已过期表示未禁言；永久禁言用 9999-12-31 23:59:59 哨兵值 */
    private LocalDateTime muteUntil;

    @Getter
    @AllArgsConstructor
    public enum Status {
        JOINED("在群"),
        QUIT("已退群"),
        ;
        /** 展示文案 */
        private final String desc;
    }
}
