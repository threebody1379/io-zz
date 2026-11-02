package io.zz.ecs.merchant.service;

import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.support.common.web.WebOperator;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 商户附件维护：附件直接归属商户（merchant_id），支持按商户批量查询与替换式写入。
 */
public interface MerchantAttachmentService {

    /** 批量查询多个商户的附件（一次 IN 查询避免 N+1，按 priority 升序） */
    Map<Long, List<MerchantAttachment>> listByMerchantIds(Collection<Long> merchantIds);

    /** 替换式写入：先按 merchant_id 删除，再全量插入（商户维度覆盖） */
    void replaceByMerchant(Long merchantId, List<MerchantAttachment> attachments, WebOperator operator);
}
