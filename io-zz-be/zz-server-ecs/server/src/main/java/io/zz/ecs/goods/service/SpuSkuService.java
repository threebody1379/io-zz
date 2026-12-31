package io.zz.ecs.goods.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * SPU 销售 SKU 只读查询：写入统一走 {@code SpuService#upsert} 的 skus 子表维护。
 *
 * <p>销售属性取值存于 goods_attr_ref（ref_type='SPU_SKU', ref_id=goods_spu_sku.id），
 * 列表 / 详情按需回填到 {@link SpuSkuDTO#getAttrs()}。
 */
public interface SpuSkuService {

    IPage<SpuSkuDTO> page(PageReq pageReq);

    List<SpuSkuDTO> list(ListReq listReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 所属 SPU ID */
        Long spuId;

        /** MDM SKU 身份 */
        Long mdSkuId;

        /** MDM SKU 编码（精确匹配） */
        @CriteriaField(field = "mdSkuCode")
        String code;

        /** MDM SKU 名称（模糊匹配） */
        @CriteriaField(field = "mdSkuName", operator = Operator.LIKE)
        String nameLike;

        EnableEnum status;

        /** 是否返回销售属性取值（goods_attr_ref） */
        @CriteriaField(ignore = true)
        Boolean needAttrs;

        /** 是否返回附件（goods_attachment） */
        @CriteriaField(ignore = true)
        Boolean needAttachments;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<SpuSku, Long>> orderByAsc;

        public QueryWrapper<SpuSku> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, SpuSku.class);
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

    /** 销售属性取值（来自 goods_attr_ref） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SpuSkuAttrValueDTO {
        Long attrId;
        String attrCode;
        String attrName;
        String attrValue;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SpuSkuDTO extends SpuSku {
        /** 销售属性取值（needAttrs=true 时回填） */
        List<SpuSkuAttrValueDTO> attrs;
        /** 附件（needAttachments=true 时回填） */
        List<Attachment> attachments;
    }
}
