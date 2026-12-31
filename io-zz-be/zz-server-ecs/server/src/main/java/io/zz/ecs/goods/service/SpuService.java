package io.zz.ecs.goods.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.Spu;
import io.zz.ecs.goods.entity.SpuSku;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品 SPU（销售层）查询与维护。
 *
 * <p>SPU 持有分类 / 销售基础信息，品牌引用 MDM 品牌 ID；SKU 身份来自 MDM，销售价 / 履约策略 /
 * 销售属性通过 {@code goods_spu_sku} 绑定在 SPU 上统一维护。
 * 请求/返回模型一律定义在 Service 接口内部。
 */
public interface SpuService {

    IPage<SpuDTO> page(PageReq pageReq);

    List<SpuDTO> list(ListReq listReq);

    /** 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组 */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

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

        Long categoryId;
        /** MDM 品牌 ID */
        Long brandId;
        EnableEnum status;

        /** 是否返回属性取值（goods_attr_ref） */
        @CriteriaField(ignore = true)
        Boolean needAttrs;

        /** 是否返回附件（goods_attachment） */
        @CriteriaField(ignore = true)
        Boolean needAttachments;

        /** 是否返回该 SPU 下绑定的销售 SKU（goods_spu_sku） */
        @CriteriaField(ignore = true)
        Boolean needSku;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Spu, Long>> orderByAsc;

        public QueryWrapper<Spu> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Spu.class);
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
        Spu spu;
        /** 属性取值（SPU 维度，存于 goods_attr_ref） */
        List<AttrRef> attrs;
        /** 附件（直接归属该 SPU，存于 goods_attachment） */
        List<Attachment> attachments;
        /** 销售 SKU 绑定：null 表示不修改，空数组表示清空该 SPU 的全部绑定 */
        List<SpuSkuUpsert> skus;
        String scene;
        WebOperator operator;
    }

    /** SPU 上维护的一条销售 SKU 绑定（主数据身份 + 电商侧销售口径） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SpuSkuUpsert {
        /** 已有绑定 ID；新增不传 */
        Long id;
        /** MDM SKU 身份（md_sku.id），必填且创建后不可改 */
        Long mdSkuId;
        BigDecimal price;
        BigDecimal marketPrice;
        Integer priority;
        EnableEnum status;
        /** 不传沿用旧值 / 新增按 MDM 物料类型推导 */
        SpuSku.ProductType type;
        /** 不传沿用旧值；空数组表示不声明、按类型缺省 */
        List<SpuSku.DeliveryType> deliveryMethods;
        /** 不传沿用旧值；权益商品必填 */
        String deliverCode;
        /** 销售属性取值（SPU_SKU 维度，存于 goods_attr_ref） */
        List<SpuSkuAttrValueReq> attrs;
        /** 附件（直接归属该销售 SKU，存于 goods_attachment） */
        List<Attachment> attachments;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SpuSkuAttrValueReq {
        Long attrId;
        String attrCode;
        String attrName;
        String attrValue;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        SpuDTO spu;
    }

    /** SPU 上的属性取值（来自 goods_attr_ref） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SpuAttrValueDTO {
        Long attrId;
        String attrCode;
        String attrName;
        String attrValue;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SpuDTO extends Spu {
        /** 属性取值（来自 goods_attr_ref，仅展示/回填用） */
        List<SpuAttrValueDTO> attrs;
        /** 附件（来自 goods_attachment，仅展示用） */
        List<Attachment> attachments;
        /** 该 SPU 下绑定的销售 SKU（needSku=true 时返回） */
        List<SpuSkuService.SpuSkuDTO> skus;
    }
}
