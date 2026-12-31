package io.zz.infra.mcs.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.mcs.dao.McsMsgLogMapper;
import io.zz.infra.mcs.dao.McsMsgMapper;
import io.zz.infra.mcs.dao.McsRuleMapper;
import io.zz.infra.mcs.entity.McsMsg;
import io.zz.infra.mcs.entity.McsMsgLog;
import io.zz.infra.mcs.entity.McsRule;
import io.zz.infra.mcs.event.inner.McsMsgEventCode;
import io.zz.infra.mcs.event.inner.payload.McsMsgUpsertedPayload;
import io.zz.infra.mcs.service.BeanConverter;
import io.zz.infra.mcs.service.McsMsgService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.StringSubstitutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class McsMsgServiceImpl extends ServiceImpl<McsMsgMapper, McsMsg> implements McsMsgService {

    private final McsRuleMapper mcsRuleMapper;
    private final McsMsgLogMapper mcsMsgLogMapper;
    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        McsMsg msg = req.getMsg();
        Zssert.checkNonNull(msg, "消息不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        McsMsgDTO exist = Optional.ofNullable(msg.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        // 特性位合并（预留：如"渠道发送特征"）
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(McsMsg::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            msg.setFeature(feature);
        }

        boolean isChanged;
        if (msg.getId() == null) {
            // ---- 新增（发送）----
            Zssert.checkNonNull(msg.getAccountId(), "收件人不能为空");

            // 按规则渲染标题/正文；非规则直发则 title/content 必须由调用方提供（直发仅站内信）
            McsRule rule = resolveRule(msg.getMcsRuleId());
            renderByRule(msg, rule);
            Zssert.checkStringNotEmpty(msg.getContent(), "消息内容不能为空");

            msg.setCreator(req.getOperator().getOperatorName());
            msg.setCreatorId(req.getOperator().getOperatorId());
            // 新消息一律待投递：渠道日志落库与逐渠道投递由 MCS_MSG_UPSERTED 事件的 SendMcsMsgHandler 异步完成，完成后置 DONE
            msg.setStatus(McsMsg.Status.PENDING);
            isChanged = true;
            save(msg);
        } else {
            // ---- 更新（消息内容修正；渠道日志不可变）----
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(msg, "id");
            isChanged = nonNullContent && updateById(msg);
        }

        McsMsgDTO upserted = list(ListReq.builder().id(msg.getId()).needLogs(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 消息发生实际变化，发事件供渠道异步处理等消费（消费需幂等）
            eventProducer.send(McsMsgEventCode.MCS_MSG_UPSERTED, McsMsgUpsertedPayload.of(upserted, exist));
        }
        return UpsertDTO.builder()
                .msg(upserted)
                .build();
    }

    /**
     * 定位规则：mcsRuleId 为空表示非规则直发（返回 null）。
     */
    private McsRule resolveRule(Long mcsRuleId) {
        if (mcsRuleId == null) {
            return null;
        }
        McsRule rule = mcsRuleMapper.selectById(mcsRuleId);
        Zssert.checkNonNull(rule, ResultCode.ENTITY_NOT_FOUND, "消息规则不存在: {0}", mcsRuleId);
        Zssert.check(rule.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS,
                "消息规则已禁用: {0}", rule.getCode());
        return rule;
    }

    /**
     * 标题/正文为空时，用规则模板 + params 经 {@link StringSubstitutor}（${key} 占位）渲染。
     */
    private void renderByRule(McsMsg msg, McsRule rule) {
        if (rule == null) {
            return;
        }
        if (StringUtils.isBlank(msg.getTitle()) && StringUtils.isNotBlank(rule.getTitle())) {
            msg.setTitle(render(rule.getTitle(), msg.getParams()));
        }
        if (StringUtils.isBlank(msg.getContent()) && StringUtils.isNotBlank(rule.getTemplateContent())) {
            msg.setContent(render(rule.getTemplateContent(), msg.getParams()));
        }
    }

    private String render(String template, Map<String, Object> params) {
        if (template == null) {
            return null;
        }
        Map<String, String> renderParams = new HashMap<>();
        if (params != null) {
            params.forEach((k, v) -> renderParams.put(k, v == null ? "" : String.valueOf(v)));
        }
        return new StringSubstitutor(renderParams).replace(template);
    }

    @Override
    public IPage<McsMsgDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<McsMsg> wrapper = req.toQueryWrapper();
        IPage<McsMsg> page = page(PageConverter.toMybatis(req, McsMsg.class), wrapper);

        IPage<McsMsgDTO> res = page.convert(beanConverter::fromMcsMsg);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<McsMsgDTO> list(ListReq req) {
        QueryWrapper<McsMsg> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<McsMsgDTO> list = list(wrapper).stream()
                .map(beanConverter::fromMcsMsg)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<McsMsgDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedLogs())) {
            return;
        }
        Set<Long> msgIds = records.stream().map(McsMsg::getId).collect(Collectors.toSet());
        List<McsMsgLog> logs = mcsMsgLogMapper.selectList(Wrappers.<McsMsgLog>lambdaQuery()
                .in(McsMsgLog::getMcsMsgId, msgIds)
                .last("limit 10000")
                .orderByAsc(McsMsgLog::getId));
        Map<Long, List<McsMsgLog>> grouped = logs.stream()
                .collect(Collectors.groupingBy(McsMsgLog::getMcsMsgId));
        records.forEach(e -> e.setLogs(grouped.getOrDefault(e.getId(), List.of())));
    }
}
