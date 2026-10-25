package io.zz.ecs.goods.service;

import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.RefTypeEnum;
import io.zz.support.common.web.WebOperator;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 商品属性关联值（通用）查询与维护。
 * <p>
 * 通用存储：属性定义（goods_attr）实际挂到 CATEGORY / SPU / SKU 上的取值，按
 * (ref_type, ref_id) 组织。一个 ref 可对应多条 ref（如 MULTI_SELECT 多选）。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface AttrRefService {

    /**
     * 批量查询多个对象的属性取值，按 refId 分组
     */
    Map<Long, List<AttrRef>> listByRefs(RefTypeEnum refType, Collection<Long> refIds);

    /**
     * 替换某个对象的全部属性取值：先删后插（ref 维度全量覆盖语义）
     */
    void replaceRefs(RefTypeEnum refType, Long refId, List<AttrRef> refs, WebOperator operator);
}
