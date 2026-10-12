package io.zz.infra.email.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.email.dao.EmailLogMapper;
import io.zz.infra.email.entity.EmailLog;
import io.zz.infra.email.entity.EmailRule;
import io.zz.infra.email.event.inner.EmailEventCode;
import io.zz.infra.email.event.inner.payload.EmailLogUpsertedPayload;
import io.zz.infra.email.service.EmailBeanConverter;
import io.zz.infra.email.service.EmailLogService;
import io.zz.infra.email.service.EmailRuleService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailLogServiceImpl extends ServiceImpl<EmailLogMapper, EmailLog> implements EmailLogService {

    private final EventProducer eventProducer;
    private final EmailBeanConverter emailBeanConverter;
    private final EmailRuleService emailRuleService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        EmailLog emailLog = req.getLog();
        Zssert.checkNonNull(emailLog, "邮件日志不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        EmailLogDTO exist = Optional.ofNullable(emailLog.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(EmailLog::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            emailLog.setFeature(feature);
        }

        boolean isChanged;
        if (emailLog.getId() == null) {
            if (emailLog.getStatus() == null) {
                emailLog.setStatus(EmailLog.Status.PENDING);
            }

            emailLog.setCreator(req.getOperator().getOperatorName());
            emailLog.setCreatorId(req.getOperator().getOperatorId());
            emailLog.setModifier(req.getOperator().getOperatorName());
            emailLog.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(emailLog);
        } else {
            // XXX: 当update中除id外其他字段都是null时，会出现sql异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(emailLog, "id");
            emailLog.setModifier(req.getOperator().getOperatorName());
            emailLog.setModifierId(req.getOperator().getOperatorId());

            isChanged = nonNullContent && updateById(emailLog);
        }

        EmailLogDTO upserted = list(ListReq.builder().id(emailLog.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(EmailEventCode.EMAIL_LOG_UPSERTED, EmailLogUpsertedPayload.of(upserted, exist));
        }
        return UpsertDTO.builder()
                .log(upserted)
                .build();
    }

    @Override
    public IPage<EmailLogDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<EmailLog> wrapper = req.toQueryWrapper();
        IPage<EmailLog> page = page(PageConverter.toMybatis(req, EmailLog.class), wrapper);

        IPage<EmailLogDTO> res = page.convert(emailBeanConverter::fromEmailLog);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<EmailLogDTO> list(ListReq req) {
        QueryWrapper<EmailLog> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<EmailLogDTO> list = list(wrapper).stream()
                .map(emailBeanConverter::fromEmailLog)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    private void assemble(List<EmailLogDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> ruleIds = records.stream()
                .map(EmailLog::getRuleId)
                .filter(e -> e != null && e > 0)
                .collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedRule())) {
            Map<Long, EmailRuleService.EmailRuleDTO> byId = CollectionUtils.isEmpty(ruleIds)
                    ? Map.of()
                    : emailRuleService.list(EmailRuleService.ListReq.builder()
                            .ids(ruleIds)
                            .limitSize(200)
                            .build()).stream()
                    .collect(Collectors.toMap(EmailRule::getId, e -> e, (a, b) -> a));
            records.forEach(e -> {
                e.setRule(byId.get(e.getRuleId()));
            });
        }
    }
}
