package io.zz.ecs.merchant.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.merchant.dao.MerchantAttachmentMapper;
import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.ecs.merchant.service.MerchantAttachmentService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 商户附件维护：附件直接归属商户（merchant_id），先删后插做全量覆盖。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MerchantAttachmentServiceImpl
        extends ServiceImpl<MerchantAttachmentMapper, MerchantAttachment>
        implements MerchantAttachmentService {

    @Override
    public Map<Long, List<MerchantAttachment>> listByMerchantIds(Collection<Long> merchantIds) {
        if (CollectionUtils.isEmpty(merchantIds)) {
            return Map.of();
        }
        return list(Wrappers.<MerchantAttachment>lambdaQuery()
                .in(MerchantAttachment::getMerchantId, merchantIds)
                .last("limit 10000"))
                .stream()
                .sorted(Comparator.comparing(MerchantAttachment::getPriority,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(MerchantAttachment::getId))
                .collect(Collectors.groupingBy(MerchantAttachment::getMerchantId));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void replaceByMerchant(Long merchantId, List<MerchantAttachment> attachments,
                                  WebOperator operator) {
        Zssert.checkNonNull(merchantId, "商户ID不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        // 先删后插：该商户下的附件全量覆盖
        remove(Wrappers.<MerchantAttachment>lambdaQuery()
                .eq(MerchantAttachment::getMerchantId, merchantId));
        if (CollectionUtils.isEmpty(attachments)) {
            return;
        }
        List<MerchantAttachment> toSave = attachments.stream()
                .filter(a -> StringUtils.isNotBlank(a.getUrl()))
                .map(a -> MerchantAttachment.builder()
                        .merchantId(merchantId)
                        .name(a.getName())
                        .usageType(Objects.requireNonNullElse(a.getUsageType(),
                                MerchantAttachment.UsageType.OTHER))
                        .fileType(Objects.requireNonNullElse(a.getFileType(),
                                MerchantAttachment.FileType.IMAGE))
                        .url(a.getUrl())
                        .priority(Objects.requireNonNullElse(a.getPriority(), 0))
                        .status(Objects.requireNonNullElse(a.getStatus(), EnableEnum.ENABLE))
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build())
                .collect(Collectors.toList());
        if (!toSave.isEmpty()) {
            saveBatch(toSave);
        }
    }
}
