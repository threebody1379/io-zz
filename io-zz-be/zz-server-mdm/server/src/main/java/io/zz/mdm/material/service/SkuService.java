package io.zz.mdm.material.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.material.dao.SkuAttrValueMapper;
import io.zz.mdm.material.entity.Material.MaterialType;
import io.zz.mdm.material.entity.Sku;
import io.zz.mdm.material.entity.SkuAttrValue;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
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
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;

import java.util.List;
import java.util.Set;

/**
 * SKU 主档：page / list / detail / upsert；status 启停，不物理删除。
 * SKU 通过 material_id 归属物料（一对多），列表/详情批量回填物料编码与名称供展示。
 */
public interface SkuService {

    IPage<SkuDTO> page(PageReq pageReq);

    List<SkuDTO> list(ListReq listReq);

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

        @CriteriaField(field = "code", operator = Operator.LIKE)
        String codeLike;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        /** 所属物料 ID（精确匹配，用于按物料查其全部 SKU） */
        Long materialId;

        /** 物料类型（精确匹配，命中 SKU 冗余列，免 join 筛选） */
        MaterialType materialType;

        /** SKU 分类 ID（精确匹配，不含下级） */
        Long categoryId;

        /** 品牌 ID（精确匹配） */
        Long brandId;

        /** SKU 条码精确匹配 */
        String barcode;

        /** 按属性值反查 SKU：必须与 attrId 搭配，attrValue 为空表示「该属性有值即可」 */
        @CriteriaField(ignore = true)
        Long attrId;

        @CriteriaField(ignore = true)
        String attrValue;

        EnableEnum status;

        /** 关键字：同时匹配 code / name / spec（OR） */
        @CriteriaField(ignore = true)
        String keyword;

        /** 是否装配扩展属性取值 */
        @CriteriaField(ignore = true)
        Boolean needAttrValues;

        /** 是否装配附件（ref_type = SKU） */
        @CriteriaField(ignore = true)
        Boolean needAttachments;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Sku, Long>> orderByAsc;

        public QueryWrapper<Sku> toQueryWrapper(ApplicationContext context) {
            QueryWrapper<Sku> wrapper = QueryWrapperHelper.fromBean(this, Sku.class);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(Sku::getCode, kw)
                        .or().like(Sku::getName, kw)
                        .or().like(Sku::getSpec, kw));
            }
            if (attrId != null) {
                List<Long> matchedIds = context.getBean(SkuAttrValueMapper.class)
                        .selectList(Wrappers.<SkuAttrValue>lambdaQuery()
                                .eq(SkuAttrValue::getAttrId, attrId)
                                .eq(StringUtils.isNotBlank(attrValue), SkuAttrValue::getAttrValue, attrValue)
                                .last("limit 1000")).stream()
                        .map(SkuAttrValue::getSkuId).distinct().toList();
                wrapper.lambda().in(Sku::getId, matchedIds.isEmpty() ? List.of(-1L) : matchedIds);
            }
            return wrapper;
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
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Sku sku;
        /** 扩展属性取值：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<SkuAttrValue> attrValues;
        /** 附件：null 不修改，空列表清空，传入列表全量覆盖（ref_type = SKU） */
        List<Attachment> attachments;
        /** 需要显式置空的属性名，如 ["categoryId", "brandId", "spec", "barcode", "remark"] */
        List<String> updateNullFields;
        /** 由 Controller 从登录上下文注入 */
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
        /** 所属物料编码 / 名称 / 规格（批量回填，仅展示用，不落本表） */
        private String materialCode;
        private String materialName;
        private String materialSpec;
        /** SKU 分类名称（批量回填，仅展示用） */
        private String categoryName;
        /** 品牌名称（按 brandId 批量回填，仅展示用） */
        private String brandName;
        /** 扩展属性取值：needAttrValues 为 true 时装配 */
        private List<SkuAttrValue> attrValues;
        /** 附件：needAttachments 为 true 时装配 */
        private List<Attachment> attachments;
    }
}
