package io.zz.infra.mcs.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.mcs.dao.McsMsgLogMapper;
import io.zz.infra.mcs.entity.McsMsgLog;
import io.zz.infra.mcs.service.BeanConverter;
import io.zz.infra.mcs.service.McsMsgLogService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 消息推送日志：以查询（管理端 + C 端"我的消息/未读"）为主，upsert 仅支持状态修改。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McsMsgLogServiceImpl extends ServiceImpl<McsMsgLogMapper, McsMsgLog> implements McsMsgLogService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        McsMsgLog log = req.getLog();
        Zssert.checkNonNull(log, "日志不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        if (log.getId() == null) {
            // ---- 新增（日志常规由投递流程写入，这里按范式兜底支持直插）----
            log.setCreator(req.getOperator().getOperatorName());
            log.setCreatorId(req.getOperator().getOperatorId());
            save(log);
        } else {
            // ---- 更新：仅允许修改状态（id + status），其余字段不接受修改 ----
            Zssert.checkNonNull(log.getStatus(), "状态不能为空");
            // 收件人校验：确认已读/回执（CONFIRMED）仅限收件人本人
            McsMsgLog stored = getById(log.getId());
            Zssert.checkNonNull(stored, ResultCode.ENTITY_NOT_FOUND, "消息日志不存在: {0}", log.getId());
            if (log.getStatus() == McsMsgLog.Status.CONFIRMED) {
                Long currentAccountId = req.getOperator().getOperatorId();
                Zssert.checkNonNull(currentAccountId, "未登录用户无法确认消息");
                Zssert.check(stored.getAccountId().equals(currentAccountId), ResultCode.INVALID_PARAMS,
                        "无权确认他人的消息");
                // 改为 CONFIRMED 时同步写入确认时间
                log.setConfirmTime(LocalDateTime.now());
            }
            // 更新前判空：避免除 id 外全 null 导致 SQL 异常
            MybatisPlusHelper.nonNullContent(log, "id");
            updateById(log);
        }

        McsMsgLogDTO upserted = list(ListReq.builder().id(log.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        // 日志状态流转属轻量写、无下游消费，本模块按需求不发事件
        return UpsertDTO.builder()
                .log(upserted)
                .build();
    }

    @Override
    public IPage<McsMsgLogDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<McsMsgLog> wrapper = req.toQueryWrapper();
        IPage<McsMsgLog> page = page(PageConverter.toMybatis(req, McsMsgLog.class), wrapper);
        return page.convert(beanConverter::fromMcsMsgLog);
    }

    @Override
    public List<McsMsgLogDTO> list(ListReq req) {
        QueryWrapper<McsMsgLog> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200))
                .orderByDesc("id");
        return list(wrapper).stream()
                .map(beanConverter::fromMcsMsgLog)
                .collect(Collectors.toList());
    }
}