package io.zz.ecs.goods.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.goods.entity.Attachment;
import io.zz.ecs.goods.entity.AttrRef;
import io.zz.ecs.goods.entity.Spu;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品 SPU（标准产品单元）查询与维护。
 * <p>
 * SPU 承载分类 / 品牌 / 基础信息，编码唯一且创建后不可变；分类 / 品牌名称冗余存储。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface SpuService {

    IPage<SpuDTO> page(PageReq pageReq);

    List<SpuDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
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
        Long brandId;
        EnableEnum status;

        /** 是否返回属性取值（goods_attr_ref）；详情/编辑表单按需打开，列表默认不返回 */
        @CriteriaField(ignore = true)
        Boolean needAttrs;
        /** 是否返回附件（goods_attachment）；仅在需要时按对象批量回填，避免列表多余查询 */
        @CriteriaField(ignore = true)
        Boolean needAttachments;
        /** 是否返回该 SPU 下的 SKU（goods_sku）；详情页按需打开，列表默认不返回 */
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
        /** 属性取值（SPU 维度，存于 goods_attr_ref；refType/refId 由后端按所属对象设置） */
        List<AttrRef> attrs;
        /** 附件（直接归属该 SPU，存于 goods_attachment；仅传 name/fileType/url/priority） */
        List<Attachment> attachments;
        String scene;
        WebOperator operator;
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

    /** SPU 下的 SKU 摘要（needSku=true 时返回，按优先级升序） */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SpuSkuDTO {
        Long id;
        String code;
        String name;
        String image;
        BigDecimal price;
        BigDecimal marketPrice;
        Integer priority;
        EnableEnum status;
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
        /** 该 SPU 下的 SKU（needSku=true 时返回） */
        List<SpuSkuDTO> skus;
    }
}
