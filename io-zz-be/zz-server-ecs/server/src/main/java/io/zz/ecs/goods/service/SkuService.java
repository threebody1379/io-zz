package io.zz.ecs.goods.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.Sku;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品 SKU（库存量单位）查询与维护。
 * <p>
 * SKU 按销售属性组合出的具体可售变体，归属一个 SPU；分类 / 品牌信息从 SPU 冗余过来。
 * 销售属性取值不落本表，统一存于 goods_attr_ref（ref_type='SKU', ref_id=sku_id），
 * 列表/详情时通过 {@link #list(ListReq)} 统一回填到 SkuDTO.attrs。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface SkuService {

    IPage<SkuDTO> page(PageReq pageReq);

    List<SkuDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /** SKU 上的销售属性取值（来自 goods_attr_ref） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SkuAttrValueDTO {
        Long attrId;
        String attrCode;
        String attrName;
        String attrValue;
    }

    /** SKU 保存时的销售属性取值请求（HTTP → Service 透传） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SkuAttrValueReq {
        Long attrId;
        String attrCode;
        String attrName;
        String attrValue;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        Long spuId;
        Long categoryId;
        Long brandId;
        EnableEnum status;

        /** 是否返回销售属性取值（goods_attr_ref）；详情/编辑表单按需打开，列表默认不返回 */
        @CriteriaField(ignore = true)
        Boolean needAttrs;
        /** 是否返回附件（goods_attachment）；仅在需要时按对象批量回填，避免列表多余查询 */
        @CriteriaField(ignore = true)
        Boolean needAttachments;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Sku, Long>> orderByAsc;

        public QueryWrapper<Sku> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Sku.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Sku sku;
        /** 销售属性取值（SKU 维度，存于 goods_attr_ref） */
        List<SkuAttrValueReq> attrs;
        /** 附件（直接归属该 SKU，存于 goods_attachment；仅传 name/fileType/url/priority） */
        List<Attachment> attachments;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        SkuDTO sku;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SkuDTO extends Sku {
        /** 销售属性取值（来自 goods_attr_ref，仅展示/回填用） */
        List<SkuAttrValueDTO> attrs;
        /** 附件（来自 goods_attachment，仅展示用） */
        List<Attachment> attachments;
    }
}
