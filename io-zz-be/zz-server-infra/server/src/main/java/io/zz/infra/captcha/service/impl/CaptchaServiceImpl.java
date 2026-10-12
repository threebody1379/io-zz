package io.zz.infra.captcha.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.captcha.dao.CaptchaMapper;
import io.zz.infra.captcha.entity.Captcha;
import io.zz.infra.captcha.event.inner.CaptchaEventCode;
import io.zz.infra.captcha.event.inner.payload.CaptchaUpsertedPayload;
import io.zz.infra.captcha.service.CaptchaBeanConverter;
import io.zz.infra.captcha.service.CaptchaRuleService;
import io.zz.infra.captcha.service.CaptchaService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 验证码记录维护：
 * - 新增：由发送流程调用（系统侧），code/recipient/ruleCode 必填；expireTime 缺省时按规则有效期补齐；
 * - 更新：校验/过期/管理侧修正状态等部分字段更新走同一 upsert。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaServiceImpl extends ServiceImpl<CaptchaMapper, Captcha> implements CaptchaService {

    private final EventProducer eventProducer;
    private final CaptchaBeanConverter captchaBeanConverter;
    private final CaptchaRuleService captchaRuleService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Captcha captcha = req.getCaptcha();
        Zssert.checkNonNull(captcha, "验证码记录不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        boolean isNew = captcha.getId() == null;
        if (isNew) {
            Zssert.checkStringNotEmpty(captcha.getRuleCode(), "规则编码(ruleCode)不能为空");
            Zssert.checkStringNotEmpty(captcha.getRecipient(), "接收方(recipient)不能为空");
            Zssert.checkStringNotEmpty(captcha.getCode(), "验证码(code)不能为空");
            if (captcha.getStatus() == null) {
                captcha.setStatus(Captcha.Status.PENDING);
            }
            if (captcha.getExpireTime() == null) {
                Long expireSeconds = captchaRuleService.list(CaptchaRuleService.ListReq.builder()
                                .code(captcha.getRuleCode())
                                .limitSize(1)
                                .build()).stream()
                        .findFirst()
                        .map(CaptchaRuleService.CaptchaRuleDTO::getExpireSeconds)
                        .orElse(null);
                Zssert.checkNonNull(expireSeconds, ResultCode.ENTITY_NOT_FOUND,
                        "验证码规则不存在或未配置有效期：" + captcha.getRuleCode());
                captcha.setExpireTime(LocalDateTime.now().plusSeconds(expireSeconds));
            }
        }

        // 旧值：用于事件 oldValue
        CaptchaDTO exist = Optional.ofNullable(captcha.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (isNew) {
            captcha.setCreator(req.getOperator().getOperatorName());
            captcha.setCreatorId(req.getOperator().getOperatorId());
            captcha.setModifier(req.getOperator().getOperatorName());
            captcha.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(captcha);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(captcha, "id");
            captcha.setModifier(req.getOperator().getOperatorName());
            captcha.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(captcha);
        }

        CaptchaDTO upserted = list(ListReq.builder().id(captcha.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(CaptchaEventCode.CAPTCHA_UPSERTED,
                    CaptchaUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .captcha(upserted)
                .build();
    }

    @Override
    public IPage<CaptchaDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Captcha> wrapper = req.toQueryWrapper();
        IPage<Captcha> page = page(PageConverter.toMybatis(req, Captcha.class), wrapper);

        IPage<CaptchaDTO> res = page.convert(captchaBeanConverter::fromCaptcha);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<CaptchaDTO> list(ListReq req) {
        QueryWrapper<Captcha> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<CaptchaDTO> list = list(wrapper).stream()
                .map(captchaBeanConverter::fromCaptcha)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<CaptchaDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedRule())) {
            return;
        }
        Set<String> ruleCodes = records.stream()
                .map(Captcha::getRuleCode)
                .filter(code -> !code.isEmpty())
                .collect(Collectors.toSet());
        if (CollectionUtils.isEmpty(ruleCodes)) {
            return;
        }
        Map<String, CaptchaRuleService.CaptchaRuleDTO> rules = captchaRuleService.list(
                        CaptchaRuleService.ListReq.builder()
                                .codes(ruleCodes)
                                .limitSize(1000)
                                .build()).stream()
                .collect(Collectors.toMap(CaptchaRuleService.CaptchaRuleDTO::getCode, e -> e, (a, b) -> a));
        records.forEach(e -> e.setRule(rules.get(e.getRuleCode())));
    }
}
