package io.zz.ecs.member.core.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.core.dao.MemberLogMapper;
import io.zz.ecs.member.core.entity.MemberLog;
import io.zz.ecs.member.core.service.BeanConverter;
import io.zz.ecs.member.core.service.MemberLogService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 会员领域通用日志：只追加不修改，与被留痕的业务动作 / 事件消费同事务。
 * 操作人取调用方传入的 operator，缺省按系统处理：member_log.creator_id 非空，
 * 未登录场景必须兜底，否则插入失败会连带业务回滚。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberLogServiceImpl extends ServiceImpl<MemberLogMapper, MemberLog>
        implements MemberLogService {

    private static final long SYS_OPERATOR_ID = 0L;
    private static final String SYS_OPERATOR_NAME = "系统";
    private static final int DEFAULT_LIMIT = 200;

    private final BeanConverter beanConverter;

    @Override
    public boolean existsByEventId(String eventId) {
        return StringUtils.isNotBlank(eventId)
                && lambdaQuery().eq(MemberLog::getEventId, eventId).count() > 0;
    }

    @Override
    public MemberLogDTO record(RecordReq req) {
        Zssert.checkNonNull(req, "会员日志不能为空");
        // 事件驱动写入的幂等：MQ 重复投递同一 eventId 时直接跳过
        if (StringUtils.isNotBlank(req.getEventId()) && existsByEventId(req.getEventId())) {
            log.info("member log skipped, duplicate eventId: {}", req.getEventId());
            return null;
        }
        Zssert.checkNonNull(req.getRefType(), "日志归属对象类型不能为空");
        Zssert.checkNonNull(req.getRefId(), "日志归属对象ID不能为空");
        Zssert.checkNonNull(req.getAction(), "日志操作类型不能为空");

        WebOperator operator = Optional.ofNullable(req.getOperator()).orElse(WebOperator.SYS);
        String operatorName = Optional.ofNullable(operator.getOperatorName()).orElse(SYS_OPERATOR_NAME);
        Long operatorId = Optional.ofNullable(operator.getOperatorId()).orElse(SYS_OPERATOR_ID);

        MemberLog log = MemberLog.builder()
                .refType(req.getRefType())
                .refId(req.getRefId())
                .refNo(Optional.ofNullable(req.getRefNo()).orElse(""))
                .eventId(req.getEventId())
                .memberId(Optional.ofNullable(req.getMemberId()).orElse(0L))
                .action(req.getAction())
                .fromStatus(req.getFromStatus())
                .toStatus(req.getToStatus())
                .content(Optional.ofNullable(req.getContent()).orElse(req.getAction().getDesc()))
                .logTime(Optional.ofNullable(req.getLogTime()).orElseGet(LocalDateTime::now))
                .creator(operatorName)
                .creatorId(operatorId)
                .build();
        save(log);
        return beanConverter.fromMemberLog(log);
    }

    @Override
    public IPage<MemberLogDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<MemberLog> page = page(PageConverter.toMybatis(req, MemberLog.class), req.toQueryWrapper());
        return page.convert(beanConverter::fromMemberLog);
    }

    @Override
    public List<MemberLogDTO> list(ListReq req) {
        QueryWrapper<MemberLog> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(DEFAULT_LIMIT));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromMemberLog)
                .collect(Collectors.toList());
    }
}
