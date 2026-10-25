package io.zz.ecs.pay.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.UpsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 支付渠道请求日志：与渠道交互的两个方向的留痕，只追加不修改（append-only）。
 * <ul>
 *     <li>{@link Direction#REQUEST}：我方主动请求渠道（下单 / 关单 / 退款），记 path / request / response / timeCost；</li>
 *     <li>{@link Direction#CALLBACK}：渠道异步通知我方（支付 / 退款回调），记 headers / request（通知原文）/ sourceIp。</li>
 * </ul>
 * 写入入口只有 {@code PayRequestLogService#record}，由支付 / 退款动作在同一业务链路内调用，
 * 便于事后追溯渠道报文、定位超时与幂等判定，不支持 upsert。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "pay_request_log", autoResultMap = true)
public class PayRequestLog extends UpsertEntity {

    /** 日志流水号前缀：与 MyBatis-Plus 雪花ID拼接成流水号（{@code LOG + IdWorker.getIdStr()}） */
    public static final String LOG_NO_PREFIX = "LOG";

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 日志流水号（唯一）：REQUEST 方向由后端生成；
     * CALLBACK 方向直接使用渠道通知ID，同时作为通知幂等键。
     */
    private String logNo;

    /** 交互方向：REQUEST-请求渠道 / CALLBACK-渠道通知 */
    private Direction direction;

    /** 业务动作，见 {@link Action} */
    private Action action;

    /** 支付渠道编码（渠道唯一识别码，渠道类型等信息按此关联 pay_channel） */
    private String channelCode;

    /** 关联单据类型：PAY-支付单 / REFUND-退款单 */
    private RefType refType;

    /** 关联单据号（refType 为 PAY 时是支付单号，为 REFUND 时是退款单号） */
    private String refNo;

    /** 业务单号 */
    private String bizNo;

    /** 渠道侧交易号 / 渠道退款号 */
    private String channelOrderNo;

    /** 渠道接口路径（REQUEST 方向，如 /v3/pay/transactions/jsapi） */
    private String path;

    /** HTTP 方法 */
    private String httpMethod;

    /** 请求内容：REQUEST 方向为我方发给渠道的报文，CALLBACK 方向为渠道通知原文 */
    private String request;

    /** 响应内容：渠道返回的报文（REQUEST 方向） */
    private String response;

    /** 请求耗时（毫秒，REQUEST 方向） */
    private Long timeCost;

    /** 处理结果，见 {@link Status} */
    private Status status;

    /** 失败原因 / 处理说明 */
    private String failedReason;

    /** 通知请求头（CALLBACK 方向，JSON） */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> headers;

    /** 来源IP（CALLBACK 方向为渠道来源IP，REQUEST 方向为下单客户端IP） */
    private String sourceIp;

    /** 日志时间：请求发出时间 / 渠道通知时间 */
    private LocalDateTime logTime;

    /**
     * 交互方向。
     */
    @Getter
    @AllArgsConstructor
    public enum Direction {
        REQUEST("请求渠道"),
        CALLBACK("渠道通知"),
        ;
        private final String desc;
    }

    /**
     * 关联单据类型。
     */
    @Getter
    @AllArgsConstructor
    public enum RefType {
        PAY("支付单"),
        REFUND("退款单"),
        ;
        private final String desc;
    }

    /**
     * 业务动作。
     */
    @Getter
    @AllArgsConstructor
    public enum Action {
        PREPAY("渠道下单", Direction.REQUEST),
        MICRO_PAY("付款码支付", Direction.REQUEST),
        QUERY("渠道查单", Direction.REQUEST),
        CLOSE("渠道关单", Direction.REQUEST),
        REVERSE("渠道撤销", Direction.REQUEST),
        REFUND("渠道退款", Direction.REQUEST),
        PAY_CALLBACK("支付通知", Direction.CALLBACK),
        REFUND_CALLBACK("退款通知", Direction.CALLBACK),
        ;

        private final String desc;
        /** 该动作固定的交互方向 */
        private final Direction direction;
    }

    /**
     * 处理结果。
     */
    @Getter
    @AllArgsConstructor
    public enum Status {
        PENDING("处理中"),
        SUCCESS("成功"),
        FAILED("失败"),
        IGNORED("已忽略"),
        ;
        private final String desc;
    }
}
