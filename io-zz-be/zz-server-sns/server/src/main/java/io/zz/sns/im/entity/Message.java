package io.zz.sns.im.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.sns.im.entity.content.AudioContent;
import io.zz.sns.im.entity.content.FileContent;
import io.zz.sns.im.entity.content.IMessageContent;
import io.zz.sns.im.entity.content.ImageContent;
import io.zz.sns.im.entity.content.LinkContent;
import io.zz.sns.im.entity.content.LocationContent;
import io.zz.sns.im.entity.content.RecallContent;
import io.zz.sns.im.entity.content.SystemContent;
import io.zz.sns.im.entity.content.TextContent;
import io.zz.sns.im.entity.content.VideoContent;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/** 内部 IM 消息主表，append-only：删除 / 撤回通过旁路记录或新增提示消息表达，不更新原消息。 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_im_message", autoResultMap = true)
public class Message extends InsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属会话 ID */
    private Long conversationId;
    /** 发送人账号（IAM account_id） */
    private Long senderId;
    /** 发送人姓名快照 */
    private String senderName;
    /** 单聊接收人账号；群聊固定为 0 */
    private Long receiverId;
    /** 消息类型，决定 content 的 JSON 结构 */
    private MsgType messageType;

    /**
     * 消息内容：结构由 {@link MsgType#getContentClass()} 决定，落库为 JSON；
     * 通用扩展仍走基类 {@code ext}，不在此承载业务内容。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> content;

    /** 引用快照（QuoteContent 结构），由服务端按被引消息生成，原文删除后仍可展示 */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> quote;

    /** 客户端幂等键，与 tenantId + senderId 共同去重 */
    private String clientMsgId;
    /** 服务端记录的发送时间，同步与撤回窗口均以此为准 */
    private LocalDateTime sendTime;

    /** 按消息类型把 content JSON 解析成对应的内容对象 */
    public IMessageContent typedContent() {
        if (content == null || messageType == null) {
            return null;
        }
        return JsonUtil.convert(content, messageType.getContentClass());
    }

    /** 消息类型：SYSTEM / RECALL 仅由服务端生成 */
    @Getter
    @AllArgsConstructor
    public enum MsgType {
        TEXT("文本", TextContent.class),
        IMAGE("图片", ImageContent.class),
        FILE("文件", FileContent.class),
        AUDIO("语音", AudioContent.class),
        VIDEO("视频", VideoContent.class),
        LINK("链接", LinkContent.class),
        LOCATION("位置", LocationContent.class),
        SYSTEM("系统提示", SystemContent.class),
        RECALL("撤回提示", RecallContent.class),
        ;
        /** 展示文案 */
        private final String desc;
        /** 该类型对应的内容类，用于 content JSON 的反序列化与校验 */
        private final Class<? extends IMessageContent> contentClass;

        /** 是否由客户端直接发送；SYSTEM / RECALL 只能由服务端生成 */
        public boolean sendable() {
            return this != SYSTEM && this != RECALL;
        }
    }
}
