package io.zz.sns.im.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.UpsertTenantEntity;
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
@TableName(value = "sns_im_conversation", autoResultMap = true)
public class Conversation extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** PRIVATE 时 accountA/accountB 归一化存放；GROUP 时 groupId 生效 */
    private Type type;
    private Long accountA;
    private Long accountB;
    private Long groupId;

    private Long lastMessageId;
    private LocalDateTime lastMessageTime;

    @Getter
    @AllArgsConstructor
    public enum Type {
        PRIVATE("单聊"),
        GROUP("群聊"),
        ;
        private final String desc;
    }
}
