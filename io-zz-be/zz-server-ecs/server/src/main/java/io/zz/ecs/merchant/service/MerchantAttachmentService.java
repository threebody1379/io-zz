package io.zz.ecs.merchant.service;

import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.ecs.merchant.entity.MerchantAttachment.RefType;
import io.zz.support.common.web.WebOperator;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 商户 / 门店附件维护：按归属对象（refType + refId）批量查询与替换式写入。
 * <p>
 * 商户级附件（证照）{@code refType = MERCHANT}，门店级附件（门头图 / 环境图）
 * {@code refType = STORE}，两者互不覆盖。
 */
public interface MerchantAttachmentService {

    /** 批量查询同一类型下多个对象的附件（一次 IN 查询避免 N+1，按 priority 升序） */
    Map<Long, List<MerchantAttachment>> listByRefs(RefType refType, Collection<Long> refIds);

    /** 替换式写入：先按 refType + refId 删除，再全量插入该对象的附件 */
    void replaceByRef(RefType refType, Long refId, List<MerchantAttachment> attachments,
                      WebOperator operator);
}
