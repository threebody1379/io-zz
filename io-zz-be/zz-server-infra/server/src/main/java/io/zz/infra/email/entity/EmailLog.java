package io.zz.infra.email.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;

/**
 * 邮件发送日志
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "email_log", autoResultMap = true)
public class EmailLog extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 关联的规则ID（冗余，便于追溯）
     */
    private Long ruleId;

    /**
     * 关联的规则编码（冗余，便于追溯）
     */
    private String ruleCode;

    /**
     * 邮件主题
     */
    private String subject;

    /**
     * 收件人列表（逗号分隔明文邮箱）
     */
    private String recipients;

    /**
     * 抄送人列表（逗号分隔明文邮箱）
     */
    private String ccMails;

    /**
     * 渲染后的邮件正文（HTML 或 TEXT）
     */
    private String content;

    /**
     * 业务参数
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> params;

    /**
     * 附件列表
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<Attachment> attachments;

    /**
     * 发送状态
     */
    private Status status;

    /**
     * 业务类型
     */
    private String bizType;

    /**
     * 业务单号
     */
    private String bizNo;

    /**
     * 邮件附件
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Attachment {
        /**
         * 附件文件名
         */
        private String fileName;

        /**
         * 附件内容（base64）
         */
        private String content;
    }

    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("待发送"),
        SENDING("发送中"),
        SENT("已发送"),
        FAILED("发送失败"),
        ;

        private final String desc;
    }

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        NEED_RETRY(1L << 0, "需要重试"),
        SYNC(1L << 1, "同步发送"),
        ASYNC(1L << 2, "异步发送"),
        ;

        private final long mask;
        private final String desc;
    }
}
