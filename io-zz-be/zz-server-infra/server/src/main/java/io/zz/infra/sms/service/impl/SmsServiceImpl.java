package io.zz.infra.sms.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import io.zz.infra.InfraResultCode;
import io.zz.infra.sms.api.SmsApi;
import io.zz.infra.sms.entity.SmsMsg;
import io.zz.infra.sms.entity.SmsTemplate;
import io.zz.infra.sms.provider.SenderProvider;
import io.zz.infra.sms.service.SmsMsgService;
import io.zz.infra.sms.service.SmsProviderService;
import io.zz.infra.sms.service.SmsService;
import io.zz.infra.sms.service.SmsTemplateService;
import io.zz.infra.sms.utils.MobileUtils;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.redis.limiter.RateLimiter;
import io.zz.support.event.tx.TransactionUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.compress.utils.Lists;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.StringSubstitutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SmsServiceImpl implements SmsService {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SmsMsgService smsMsgService;
    private final SmsTemplateService smsTemplateService;
    private final SmsProviderService smsProviderService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void enqueue(SmsApi.SendReq req, Set<SmsMsg.Feature> enableFeatures, String scene) {
        Zssert.checkNonNull(req, "短信入参不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(req.getCode(), "短信模板编码不能为空");
        Zssert.checkNotEmpty(req.getMobiles(), InfraResultCode.SMS_MOBILE_NOT_EXIST);

        // 模板必须存在且启用（规则 + 限流器，带缓存）
        SmsTemplateService.RateLimitedSmsTemplate limited = smsTemplateService.getRateLimitedByCode(req.getCode());
        SmsTemplateService.SmsTemplateDTO template = limited.getTemplate();
        Zssert.isTrue(template.getStatus() == SmsTemplate.Status.ENABLED,
                ResultCode.INVALID_PARAMS, "短信模板未启用: " + template.getCode());
        RateLimiter rateLimiter = limited.getRateLimiter();

        // 组装渲染参数：注入通用时间戳，便于模板使用
        Map<String, Object> renderParams = new HashMap<>();
        renderParams.put("_timestamp", TIME_FORMATTER.format(LocalDateTime.now()));
        if (!CollectionUtils.isEmpty(req.getParams())) {
            renderParams.putAll(req.getParams());
        }

        // 渲染内容（同一模板 + 参数，所有手机号内容一致）
        String content = new StringSubstitutor(renderParams)
                .replace(StringUtils.defaultString(template.getContent()));
        Zssert.checkStringNotEmpty(content, InfraResultCode.SMS_BUILD_ERROR);

        // 同一批次共享批次ID，便于供应商一次提交与事后追溯
        long batchId = IdWorker.getId();
        List<Long> createdIds = Lists.newArrayList();
        for (String mobile : req.getMobiles()) {
            MobileUtils.MobileParseResult parse = MobileUtils.parseMobile(mobile);
            Zssert.isTrue(parse.isValid(), InfraResultCode.SMS_MOBILE_NOT_EXIST, "非法手机号: " + mobile);

            if (rateLimiter != null) {
                Zssert.isTrue(rateLimiter.tryAcquire(mobile), "短信发送频率超限: " + mobile);
            }

            SmsMsgService.UpsertDTO upserted = smsMsgService.upsert(SmsMsgService.UpsertReq.builder()
                    .msg(SmsMsg.builder()
                            .templateId(template.getId())
                            .templateCode(template.getCode())
                            .mobile(mobile)
                            .status(SmsMsg.Status.PROCESSING)
                            .contentParams(req.getParams())
                            .content(content)
                            .bizType(req.getBizType())
                            .bizNo(req.getBizNo())
                            .batchId(batchId)
                            .build())
                    .enableFeatures(enableFeatures)
                    .scene(scene)
                    .operator(req.getOperator())
                    .build());
            createdIds.add(upserted.getMsg().getId());
        }

        // 同步发送：事务提交后立即发送本批消息，调用方等待发送完成（异常不会影响已创建的短信消息，由 send 内降级/重试处理）
        if (!CollectionUtils.isEmpty(enableFeatures) && enableFeatures.contains(SmsMsg.Feature.SYNC)) {
            TransactionUtils.afterCommit(() -> send(Set.copyOf(createdIds)));
        }
    }

    @Override
    public void send(Set<Long> ids) {
        Zssert.checkNotEmpty(ids, "待发送的消息ID不能为空");
        List<SmsMsgService.SmsMsgDTO> msgs = smsMsgService.list(SmsMsgService.ListReq.builder()
                .ids(ids)
                .limitSize(ids.size())
                .build());
        // 幂等：仅处理待发送状态，避免 job 多实例/重复触发重复发送
        msgs.stream()
                .filter(e -> e.getStatus() == SmsMsg.Status.PROCESSING
                || e.getStatus() == SmsMsg.Status.FAILED)
                .collect(Collectors.groupingBy(this::templateKey))
                .forEach((key, group) -> sendGroup(group));
    }

    private String templateKey(SmsMsgService.SmsMsgDTO msg) {
        return msg.getTemplateId() == null ? String.valueOf(msg.getTemplateCode()) : String.valueOf(msg.getTemplateId());
    }

    /**
     * 同一模板的消息组成一批，按供应商优先级逐个提交：
     * 供应商返回明细时逐条结算成功项，失败项降级到下一供应商重试；
     * 所有供应商均失败则标记失败并累计重试次数，交由下次 job 重试。
     */
    private void sendGroup(List<SmsMsgService.SmsMsgDTO> group) {
        SmsMsgService.SmsMsgDTO first = group.get(0);
        SmsTemplateService.SmsTemplateDTO template = getTemplate(first);
        Zssert.isTrue(template.getStatus() == SmsTemplate.Status.ENABLED,
                ResultCode.INVALID_PARAMS, "短信模板已禁用: " + template.getCode());

        int maxRetryCount = Optional.ofNullable(template.getMaxRetryCount()).orElse(3);
        // 超过最大重试次数 → 终态失败，不再尝试
        group.stream()
                .filter(e -> Optional.ofNullable(e.getFailCount()).orElse(0) >= maxRetryCount)
                .forEach(e -> updateStatus(e, SmsMsg.Status.FAILED, null, LocalDateTime.now(), e.getFailCount(), null));

        // 剩余待发送：mobile -> msg
        Map<String, SmsMsgService.SmsMsgDTO> remaining = group.stream()
                .filter(e -> Optional.ofNullable(e.getFailCount()).orElse(0) < maxRetryCount)
                .collect(Collectors.toMap(SmsMsg::getMobile, e -> e, (a, b) -> a));
        if (remaining.isEmpty()) {
            return;
        }

        List<SmsTemplate.ProviderMeta> providers = selectProviders(template);
        String batchId = group.stream().map(SmsMsg::getBatchId).filter(Objects::nonNull)
                .findFirst().map(String::valueOf).orElse(null);

        for (SmsTemplate.ProviderMeta meta : providers) {
            if (remaining.isEmpty()) {
                break;
            }
            SenderProvider provider = smsProviderService.getByCode(meta.getCode())
                    .orElseThrow(() -> InfraResultCode.SMS_PROVIDER_NOT_EXIST
                            .toException("短信供应商不存在: " + meta.getCode()))
                    .getProvider();

            List<String> mobiles = new ArrayList<>(remaining.keySet());
            try {
                SenderProvider.SendResp resp = provider.send(SenderProvider.SendReq.builder()
                        .batchId(batchId)
                        .mobiles(mobiles)
                        .smsType(template.getType())
                        .msgCode(meta.getMsgCode())
                        .signName(meta.getSignName())
                        .contentParams(first.getContentParams())
                        .content(StringUtils.defaultString(first.getContent()))
                        .build());

                // 供应商未返回明细时，整批视为成功
                if (resp == null || CollectionUtils.isEmpty(resp.getItems())) {
                    remaining.forEach((mobile, msg) ->
                            updateStatus(msg, SmsMsg.Status.DELIVERED, meta, LocalDateTime.now(), msg.getFailCount(), null));
                    remaining.clear();
                    break;
                }

                // 按明细逐条结算：成功项标记 DELIVERED，失败项留给下一供应商重试
                Map<String, SenderProvider.SendResp.SendRespItem> itemMap = resp.getItems().stream()
                        .filter(e -> StringUtils.isNotBlank(e.getMobile()))
                        .collect(Collectors.toMap(SenderProvider.SendResp.SendRespItem::getMobile, e -> e, (a, b) -> a));
                for (String mobile : new ArrayList<>(remaining.keySet())) {
                    SmsMsgService.SmsMsgDTO msg = remaining.get(mobile);
                    SenderProvider.SendResp.SendRespItem item = itemMap.get(mobile);
                    if (item != null && Boolean.TRUE.equals(item.getSuccess())) {
                        updateStatus(msg, SmsMsg.Status.DELIVERED, meta, LocalDateTime.now(), msg.getFailCount(), item.getBizId());
                        remaining.remove(mobile);
                    }
                }
            } catch (Exception e) {
                log.error("send sms failed with provider={}, batchId={}, mobiles={}, error={}",
                        meta.getCode(), batchId, mobiles, e.getMessage(), e);
            }
        }

        // 所有供应商均失败 → 标记失败并累计重试次数
        remaining.forEach((mobile, msg) ->
                updateStatus(msg, SmsMsg.Status.FAILED, null, LocalDateTime.now(),
                        Optional.ofNullable(msg.getFailCount()).orElse(0) + 1, null));
    }

    private SmsTemplateService.SmsTemplateDTO getTemplate(SmsMsgService.SmsMsgDTO msg) {
        if (msg.getTemplateId() != null) {
            return smsTemplateService.list(SmsTemplateService.ListReq.builder()
                            .id(msg.getTemplateId())
                            .limitSize(1)
                            .build()).stream()
                    .findFirst()
                    .orElseThrow(InfraResultCode.SMS_TEMPLATE_NOT_EXIST::toException);
        }
        return smsTemplateService.getRateLimitedByCode(msg.getTemplateCode()).getTemplate();
    }

    private List<SmsTemplate.ProviderMeta> selectProviders(SmsTemplateService.SmsTemplateDTO template) {
        List<SmsTemplate.ProviderMeta> providers = Optional.ofNullable(template.getProviders()).orElse(List.of()).stream()
                .filter(e -> StringUtils.isNotBlank(e.getCode()))
                .sorted(Comparator.comparing(e -> Optional.ofNullable(e.getPriority()).orElse(Integer.MAX_VALUE)))
                .collect(Collectors.toList());
        Zssert.checkNotEmpty(providers, ResultCode.INVALID_PARAMS, "短信模板未配置供应商");
        return providers;
    }

    private void updateStatus(SmsMsgService.SmsMsgDTO msg, SmsMsg.Status status,
                              SmsTemplate.ProviderMeta providerMeta, LocalDateTime sendTime, Integer failCount, String providerMsgId) {
        smsMsgService.upsert(SmsMsgService.UpsertReq.builder()
                .msg(SmsMsg.builder()
                        .id(msg.getId())
                        .status(status)
                        .providerMeta(providerMeta)
                        .sendTime(sendTime)
                        .failCount(failCount)
                        .providerMsgId(providerMsgId)
                        .build())
                .scene("短信发送状态更新:" + status.name())
                .operator(WebOperator.SYS)
                .build());
    }
}
