package io.zz.ecs.pay.service;

import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.PayOrder;
import io.zz.ecs.pay.entity.PayRefund;
import io.zz.ecs.pay.entity.PayRequestLog;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 支付中心统一的对象转换器（渠道 / 支付单 / 退款单 / 请求日志共用）。
 * <p>
 * 注意：implementationName 指定唯一实现类名，避免与同应用内其它 {@code BeanConverter} 的
 * MapStruct 实现类（Spring bean 名）冲突。
 */
@Mapper(componentModel = "spring", implementationName = "PayBeanConverterImpl")
public interface PayBeanConverter {

    /**
     * 必须禁用 builder 模式。
     * DTO 带 @SuperBuilder，MapStruct 1.6 默认会探测 builder() 并采用 builder 模式生成映射；
     * 部分字段 getter 大小写推断与 builder 方法不匹配，导致字段被静默跳过、转换后为 null。
     * 改用无参构造 + setter 后可正常映射。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    PayChannelService.PayChannelDTO fromPayChannel(PayChannel channel);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    PayOrderQueryService.PayOrderDTO fromPayOrder(PayOrder order);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    PayRefundQueryService.PayRefundDTO fromPayRefund(PayRefund refund);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    PayRequestLogService.PayRequestLogDTO fromPayRequestLog(PayRequestLog requestLog);
}
