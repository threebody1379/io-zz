package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.AttachmentMapper;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.ecs.goods.service.AttachmentService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
 * 商品附件维护：附件直接归属某个对象（ref_type + ref_id）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentServiceImpl extends ServiceImpl<AttachmentMapper, Attachment>
        implements AttachmentService {

    private final AttachmentMapper attachmentMapper;

    @Override
    public Map<Long, List<Attachment>> listByRefs(RefTypeEnum refType, Collection<Long> refIds) {
        if (refType == null || CollectionUtils.isEmpty(refIds)) {
            return Map.of();
        }
        return list(Wrappers.<Attachment>lambdaQuery()
                .eq(Attachment::getRefType, refType)
                .in(Attachment::getRefId, refIds)
                .last("limit 10000"))
                .stream()
                .sorted(Comparator.comparing(Attachment::getPriority,
                        Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Attachment::getId))
                .collect(Collectors.groupingBy(Attachment::getRefId));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void replaceByRef(RefTypeEnum refType, Long refId, List<Attachment> attachments,
                             WebOperator operator) {
        Zssert.checkNonNull(refType, "归属对象类型不能为空");
        Zssert.checkNonNull(refId, "归属对象ID不能为空");
        // 先删后插：该对象下的附件全量覆盖
        remove(Wrappers.<Attachment>lambdaQuery()
                .eq(Attachment::getRefType, refType)
                .eq(Attachment::getRefId, refId));
        if (CollectionUtils.isEmpty(attachments)) {
            return;
        }
        List<Attachment> toSave = attachments.stream()
                .filter(a -> a.getUrl() != null && !a.getUrl().isBlank())
                .map(a -> Attachment.builder()
                        .refType(refType)
                        .refId(refId)
                        .name(a.getName())
                        .fileType(a.getFileType() == null ? Attachment.FileTypeEnum.IMAGE : a.getFileType())
                        .url(a.getUrl())
                        .priority(Objects.requireNonNullElse(a.getPriority(), 0))
                        .status(a.getStatus() == null ? io.zz.support.common.enums.EnableEnum.ENABLE : a.getStatus())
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
