package io.zz.ecs.goods.service;

import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.support.common.web.WebOperator;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 商品附件维护：附件直接归属某个对象（ref_type + ref_id），支持按对象批量查询与替换式写入。
 */
public interface AttachmentService {

    /** 批量查询多个对象的附件（按 ref_id 分组，一次 IN 查询避免 N+1，按 priority 升序） */
    Map<Long, List<Attachment>> listByRefs(RefTypeEnum refType, Collection<Long> refIds);

    /** 替换式写入：先按 (ref_type, ref_id) 删除，再全量插入（ref 维度覆盖） */
    void replaceByRef(RefTypeEnum refType, Long refId, List<Attachment> attachments, WebOperator operator);
}
