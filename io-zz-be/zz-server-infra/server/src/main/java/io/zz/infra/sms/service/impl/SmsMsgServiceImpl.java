package io.zz.infra.sms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.sms.dao.SmsMsgMapper;
import io.zz.infra.sms.entity.SmsMsg;
import io.zz.infra.sms.entity.SmsTemplate;
import io.zz.infra.sms.event.inner.SmsEventCode;
import io.zz.infra.sms.event.inner.payload.SmsMsgUpsertedPayload;
import io.zz.infra.sms.service.SmsBeanConverter;
import io.zz.infra.sms.service.SmsMsgService;
import io.zz.infra.sms.service.SmsTemplateService;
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
public class SmsMsgServiceImpl extends ServiceImpl<SmsMsgMapper, SmsMsg> implements SmsMsgService {

    private final EventProducer eventProducer;
    private final SmsBeanConverter smsBeanConverter;
    private final SmsTemplateService smsTemplateService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        SmsMsg smsMsg = req.getMsg();
        Zssert.checkNonNull(smsMsg, "短信消息不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        SmsMsgDTO exist = Optional.ofNullable(smsMsg.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        // 同步/异步发送等特征以位运算合并到 feature 字段
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(SmsMsg::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            smsMsg.setFeature(feature);
        }

        boolean isChanged;
        if (smsMsg.getId() == null) {
            Zssert.checkStringNotEmpty(smsMsg.getMobile(), "接收手机号不能为空");
            if (smsMsg.getStatus() == null) {
                smsMsg.setStatus(SmsMsg.Status.PROCESSING);
            }
            if (smsMsg.getFailCount() == null) {
                smsMsg.setFailCount(0);
            }

            smsMsg.setCreator(req.getOperator().getOperatorName());
            smsMsg.setCreatorId(req.getOperator().getOperatorId());
            smsMsg.setModifier(req.getOperator().getOperatorName());
            smsMsg.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(smsMsg);
        } else {
            // XXX: 当update中除id外其他字段都是null时，会出现sql异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(smsMsg, "id");
            smsMsg.setModifier(req.getOperator().getOperatorName());
            smsMsg.setModifierId(req.getOperator().getOperatorId());

            isChanged = nonNullContent && updateById(smsMsg);
        }

        SmsMsgDTO upserted = list(ListReq.builder().id(smsMsg.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 消息发生实际变化，发事件供异步发送/回执更新消费
            eventProducer.send(SmsEventCode.SMS_MSG_UPSERTED, SmsMsgUpsertedPayload.of(upserted, exist));
        }
        return UpsertDTO.builder()
                .msg(upserted)
                .build();
    }

    @Override
    public IPage<SmsMsgDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<SmsMsg> wrapper = req.toQueryWrapper();
        IPage<SmsMsg> page = page(PageConverter.toMybatis(req, SmsMsg.class), wrapper);

        IPage<SmsMsgDTO> res = page.convert(smsBeanConverter::fromSmsMsg);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<SmsMsgDTO> list(ListReq req) {
        QueryWrapper<SmsMsg> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<SmsMsgDTO> list = list(wrapper).stream()
                .map(smsBeanConverter::fromSmsMsg)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    private void assemble(List<SmsMsgDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (!BooleanUtils.isTrue(req.getNeedTemplate())) {
            return;
        }
        Set<Long> templateIds = records.stream()
                .map(SmsMsg::getTemplateId)
                .filter(e -> e != null && e > 0)
                .collect(Collectors.toSet());
        if (CollectionUtils.isEmpty(templateIds)) {
            return;
        }
        Map<Long, SmsTemplateService.SmsTemplateDTO> templates = smsTemplateService.list(
                        SmsTemplateService.ListReq.builder()
                                .ids(templateIds)
                                .limitSize(200)
                                .build()).stream()
                .collect(Collectors.toMap(SmsTemplate::getId, e -> e, (a, b) -> a));
        records.forEach(e -> e.setTemplate(templates.get(e.getTemplateId())));
    }
}
