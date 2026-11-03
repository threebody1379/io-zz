package io.zz.ecs.order.service.impl;

import io.zz.ecs.order.dao.OrderLogMapper;
import io.zz.ecs.order.entity.OrderLog;
import io.zz.ecs.order.service.OrderLogService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 订单操作日志：只追加不修改，与被留痕的业务动作同事务（业务回滚时日志一并回滚）。
 * <p>
 * 操作人取调用方传入的 operator，缺省按系统处理：{@code order_log.creator_id} 非空，
 * 未登录场景必须兜底，否则插入失败会连带业务回滚。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderLogServiceImpl implements OrderLogService {

    private static final long SYS_OPERATOR_ID = 0L;
    private static final String SYS_OPERATOR_NAME = "系统";

    private final OrderLogMapper orderLogMapper;

    @Override
    public void record(RecordReq req) {
        Zssert.checkNonNull(req, "订单日志不能为空");
        Zssert.checkNonNull(req.getOrderId(), "订单日志所属订单不能为空");
        Zssert.checkNonNull(req.getAction(), "订单日志操作类型不能为空");

        WebOperator operator = Optional.ofNullable(req.getOperator()).orElse(WebOperator.SYS);
        String operatorName = Optional.ofNullable(operator.getOperatorName()).orElse(SYS_OPERATOR_NAME);
        Long operatorId = Optional.ofNullable(operator.getOperatorId()).orElse(SYS_OPERATOR_ID);

        orderLogMapper.insert(OrderLog.builder()
                .orderId(req.getOrderId())
                .orderNo(req.getOrderNo())
                .action(req.getAction())
                .fromStatus(req.getFromStatus())
                .toStatus(req.getToStatus())
                .content(Optional.ofNullable(req.getContent()).orElse(req.getAction().getDesc()))
                .logTime(Optional.ofNullable(req.getLogTime()).orElseGet(LocalDateTime::now))
                .creator(operatorName)
                .creatorId(operatorId)
                .modifier(operatorName)
                .modifierId(operatorId)
                .build());
    }
}
