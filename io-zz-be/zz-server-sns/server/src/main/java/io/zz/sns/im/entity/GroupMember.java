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

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_group_member", autoResultMap = true)
public class GroupMember extends UpsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long groupId;
    private Long accountId;
    private LocalDateTime joinTime;
    private Status status;
    /** 成员禁言到期时间，null 或已过期表示未禁言 */
    private LocalDateTime muteUntil;

    @Getter
    @AllArgsConstructor
    public enum Status {
        JOINED("在群"),
        QUIT("已退群"),
        ;
        private final String desc;
    }
}
