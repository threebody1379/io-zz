package io.zz.infra.sms.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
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
@TableName(value = "sms_msg", autoResultMap = true)
public class SmsMsg extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 关联的模板ID（冗余，便于追溯）
     */
    private Long templateId;

    /**
     * 关联的模板编码（冗余，便于追溯）
     */
    private String templateCode;

    /**
     * 接收手机号
     */
    private String mobile;

    /**
     * 发送状态
     */
    private Status status;

    /**
     * 提交到供应商时间
     */
    private LocalDateTime sendTime;

    /**
     * 供应商回执时间
     */
    private LocalDateTime reportTime;

    /**
     * 渲染短信内容时的业务参数
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> contentParams;

    /**
     * 最终渲染后的短信内容
     */
    private String content;

    /**
     * 业务类型
     */
    private String bizType;

    /**
     * 业务单号
     */
    private String bizNo;

    /**
     * 批量发送批次ID
     */
    private Long batchId;

    /**
     * 当前发送的供应商信息快照
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private SmsTemplate.ProviderMeta providerMeta;

    private String providerMsgId;

    /**
     * 已失败重试次数
     */
    private Integer failCount;

    public enum Status {
        // 处理中
        PROCESSING,
        // 已发送到供应商
        DELIVERED,
        // 发送到供应商过程失败
        FAILED,
        // 用户已收到
        RECEIVED,
        // 发送成功但用户未收到
        UNRECEIVED
    }

    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        // 同步发送（入队后等待发送完成返回）
        SYNC(1L << 1, "同步发送"),
        // 异步发送（入队后由事件触发发送，不阻塞调用方）
        ASYNC(1L << 2, "异步发送"),
        ;

        private final long mask;
        private final String desc;
    }
}
