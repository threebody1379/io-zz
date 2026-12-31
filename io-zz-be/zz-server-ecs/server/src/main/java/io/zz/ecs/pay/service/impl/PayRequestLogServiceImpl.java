package io.zz.ecs.pay.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.pay.dao.PayRequestLogMapper;
import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.ecs.pay.service.PayBeanConverter;
import io.zz.ecs.pay.service.PayRequestLogService;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 支付渠道请求日志：查询走标准分页/列表/统计；写入只有 record（append-only）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayRequestLogServiceImpl extends ServiceImpl<PayRequestLogMapper, PayRequestLog> implements PayRequestLogService {

    private final PayBeanConverter beanConverter;

    @Override
    public IPage<PayRequestLogDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<PayRequestLog> wrapper = req.toQueryWrapper();
        IPage<PayRequestLog> page = page(PageConverter.toMybatis(req, PayRequestLog.class), wrapper);

        return page.convert(beanConverter::fromPayRequestLog);
    }

    @Override
    public List<PayRequestLogDTO> list(ListReq req) {
        QueryWrapper<PayRequestLog> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromPayRequestLog)
                .collect(Collectors.toList());
    }

    @Override
    public boolean existsByLogNo(String logNo) {
        if (!StringUtils.hasText(logNo)) {
            return false;
        }
        return lambdaQuery().eq(PayRequestLog::getLogNo, logNo).exists();
    }

    /**
     * 独立事务落库：渠道请求 / 通知日志属于审计数据，业务事务回滚时也必须保留。
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Throwable.class)
    public PayRequestLogDTO record(RecordReq req) {
        Zssert.checkNonNull(req.getDirection(), "交互方向不能为空");
        Zssert.checkNonNull(req.getAction(), "业务动作不能为空");
        Zssert.checkNonNull(req.getStatus(), "处理结果不能为空");

        // CALLBACK 方向 logNo 即渠道通知ID：重复投递直接返回已有日志，避免撞唯一键
        String logNo = Optional.ofNullable(req.getLogNo()).filter(StringUtils::hasText)
                .orElseGet(() -> PayRequestLog.LOG_NO_PREFIX + IdWorker.getIdStr());
        PayRequestLog existing = lambdaQuery().eq(PayRequestLog::getLogNo, logNo).one();
        if (existing != null) {
            log.info("渠道交互日志重复，返回已有记录: logNo={}", logNo);
            return beanConverter.fromPayRequestLog(existing);
        }

        // 回调入口无登录上下文，操作人缺省为系统
        WebOperator operator = Optional.ofNullable(req.getOperator()).orElse(WebOperator.SYS);

        PayRequestLog requestLog = PayRequestLog.builder()
                .logNo(logNo)
                .direction(req.getDirection())
                .action(req.getAction())
                .channelCode(req.getChannelCode())
                .refType(req.getRefType())
                .refNo(Optional.ofNullable(req.getRefNo()).orElse(""))
                .bizNo(Optional.ofNullable(req.getBizNo()).orElse(""))
                .channelOrderNo(Optional.ofNullable(req.getChannelOrderNo()).orElse(""))
                .path(Optional.ofNullable(req.getPath()).orElse(""))
                .httpMethod(Optional.ofNullable(req.getHttpMethod()).orElse("POST"))
                // TODO 付款码、证件号、openid 等敏感信息落库前需掩码，脱敏逻辑后续补齐
                .request(req.getRequest())
                .response(req.getResponse())
                .timeCost(req.getTimeCost())
                .status(req.getStatus())
                .failedReason(Optional.ofNullable(req.getFailedReason()).orElse(""))
                .headers(req.getHeaders())
                .sourceIp(Optional.ofNullable(req.getSourceIp()).orElse(""))
                .logTime(Optional.ofNullable(req.getLogTime()).orElse(LocalDateTime.now()))
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .build();
        save(requestLog);
        log.info("pay request logged: logNo={}, direction={}, action={}, status={}",
                requestLog.getLogNo(), requestLog.getDirection(), requestLog.getAction(), requestLog.getStatus());
        return beanConverter.fromPayRequestLog(requestLog);
    }
}
