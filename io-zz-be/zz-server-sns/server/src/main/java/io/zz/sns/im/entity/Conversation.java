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

/** 内部 IM 会话：单聊由双方账号（归一化后）唯一标识，群聊由 groupId 唯一标识；同时保存最新消息游标。 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_conversation", autoResultMap = true)
public class Conversation extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** PRIVATE 时 accountA/accountB 生效，GROUP 时 groupId 生效 */
    private Type type;
    /** 单聊双方账号，按 min/max 归一化；群聊为 0 */
    private Long accountA;
    /** 单聊双方账号，按 min/max 归一化；群聊为 0 */
    private Long accountB;
    /** 群聊对应的群 ID；单聊为 0 */
    private Long groupId;

    /** 当前会话最新消息 ID，发送与系统提示都会推进 */
    private Long lastMessageId;
    /** 当前会话最新消息时间 */
    private LocalDateTime lastMessageTime;

    @Getter
    @AllArgsConstructor
    public enum Type {
        PRIVATE("单聊"),
        GROUP("群聊"),
        ;
        /** 展示文案 */
        private final String desc;
    }
}
