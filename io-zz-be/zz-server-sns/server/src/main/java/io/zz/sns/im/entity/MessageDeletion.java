package io.zz.sns.im.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_message_deletion", autoResultMap = true)
public class MessageDeletion extends InsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;
    private Long accountId;
    private Long messageId;
    private DeleteType deleteType;

    @Getter
    @AllArgsConstructor
    public enum DeleteType {
        MESSAGE("按消息删除"),
        CHAT("按会话删除"),
        ;
        private final String desc;
    }
}
