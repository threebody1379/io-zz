package io.zz.ecs.merchant.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.merchant.dao.MerchantAttachmentMapper;
import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.ecs.merchant.entity.MerchantAttachment.RefType;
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
 * 商户 / 门店附件维护：按 refType + refId 维度先删后插做全量覆盖。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MerchantAttachmentServiceImpl
        extends ServiceImpl<MerchantAttachmentMapper, MerchantAttachment>
        implements MerchantAttachmentService {

    @Override
    public Map<Long, List<MerchantAttachment>> listByRefs(RefType refType, Collection<Long> refIds) {
        if (refType == null || CollectionUtils.isEmpty(refIds)) {
            return Map.of();
        }
        return list(Wrappers.<MerchantAttachment>lambdaQuery()
                        .eq(MerchantAttachment::getRefType, refType)
                        .in(MerchantAttachment::getRefId, refIds)
                        .last("limit 10000"))
                .stream()
                .sorted(Comparator.comparing(MerchantAttachment::getPriority,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(MerchantAttachment::getId))
                .collect(Collectors.groupingBy(MerchantAttachment::getRefId));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void replaceByRef(RefType refType, Long refId, List<MerchantAttachment> attachments,
                             WebOperator operator) {
        Zssert.checkNonNull(refType, "归属对象类型不能为空");
        Zssert.checkNonNull(refId, "归属对象ID不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        // 先删后插：同一归属对象全量覆盖，不影响其它对象的附件
        remove(Wrappers.<MerchantAttachment>lambdaQuery()
                .eq(MerchantAttachment::getRefType, refType)
                .eq(MerchantAttachment::getRefId, refId));
        if (CollectionUtils.isEmpty(attachments)) {
            return;
        }
        List<MerchantAttachment> toSave = attachments.stream()
                .filter(a -> StringUtils.isNotBlank(a.getUrl()))
                .map(a -> MerchantAttachment.builder()
                        .refType(refType)
                        .refId(refId)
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
