package io.zz.sns.im.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_message", autoResultMap = true)
public class Message extends InsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;
    private Long senderId;
    private String senderName;
    private Long receiverId;
    private MsgType messageType;
    private String content;
    private String clientMsgId;
    private LocalDateTime sendTime;

    /** 文件元信息（fileKey/url/fileName/fileSize/md5）或撤回目标 recallOf */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> ext;

    @Getter
    @AllArgsConstructor
    public enum MsgType {
        TEXT("文本"),
        IMAGE("图片"),
        FILE("文件"),
        SYSTEM("系统提示"),
        RECALL("撤回提示"),
        ;
        private final String desc;
    }
}
