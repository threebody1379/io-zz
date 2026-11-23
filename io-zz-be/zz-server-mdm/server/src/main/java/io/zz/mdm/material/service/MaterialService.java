package io.zz.mdm.material.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Log;
import io.zz.mdm.material.dao.MaterialAttrValueMapper;
import io.zz.mdm.material.dao.MaterialBarcodeMapper;
import io.zz.mdm.material.entity.Material;
import io.zz.mdm.material.entity.Material.MaterialType;
import io.zz.mdm.material.entity.MaterialAttrValue;
import io.zz.mdm.material.entity.MaterialBarcode;
import io.zz.mdm.material.entity.MaterialUnitConversion;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * 物料主档：page / list / detail / upsert；status 启停，不物理删除。
 * 条码独立成表（可反查），扩展属性取值 / 单位换算 / 附件作为子表在 upsert 中全量维护。
 */
public interface MaterialService {

    IPage<MaterialDTO> page(PageReq pageReq);

    List<MaterialDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /** 扫码解析：条码 → 物料 + 条码单位 + 折算系数 + 折算后的基础单位数量（仅启用物料可解析） */
    ResolveBarcodeDTO resolveBarcode(ResolveBarcodeReq req);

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

        MaterialType materialType;

        Long categoryId;

        /** 品牌 ID（精确匹配，不含下级，品牌为平表） */
        Long brandId;

        String baseUnitCode;

        EnableEnum status;

        /** 关键字：同时匹配 code / name / spec（OR），用于仓库按助记码或规格粗搜 */
        @CriteriaField(ignore = true)
        String keyword;

        /** 按条码精确反查物料（条码在子表，先查子表 id 再约束主表） */
        @CriteriaField(ignore = true)
        String barcode;

        /** 按属性值反查物料：必须与 attrId 搭配，attrValue 为空表示「该属性有值即可」 */
        @CriteriaField(ignore = true)
        Long attrId;

        @CriteriaField(ignore = true)
        String attrValue;

        /** 列表是否装配条码列表 */
        @CriteriaField(ignore = true)
        Boolean needBarcodes;

        /** 列表是否从已装配的条码中解析主条码 */
        @CriteriaField(ignore = true)
        Boolean needPrimaryBarcode;

        /** 是否装配物料的扩展属性取值 */
        @CriteriaField(ignore = true)
        Boolean needAttrValues;

        /** 是否装配物料的单位换算行 */
        @CriteriaField(ignore = true)
        Boolean needUnitConversions;

        /** 是否装配物料的附件 */
        @CriteriaField(ignore = true)
        Boolean needAttachments;

        /** 是否装配物料的变更日志（倒序，最多 10000 条） */
        @CriteriaField(ignore = true)
        Boolean needLogs;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Material, Long>> orderByAsc;

        /**
         * 完整查询条件：Bean 字段等值映射 + 关键字模糊匹配 + 条码/属性子表反查。
         * 条码与属性取值在子表，需从容器取 Mapper 先反查 materialId，再约束主表（主表查询天然带租户隔离）。
         */
        public QueryWrapper<Material> toQueryWrapper(ApplicationContext context) {
            QueryWrapper<Material> wrapper = QueryWrapperHelper.fromBean(this, Material.class);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(Material::getCode, kw).or()
                        .like(Material::getName, kw).or()
                        .like(Material::getSpec, kw));
            }
            // 条码在子表：先按条码取出 materialId 再约束主表，走 uk(tenant_id, code)，不做全表 JSON 扫描
            if (StringUtils.isNotBlank(barcode)) {
                List<Long> barcodeMatchedIds = context.getBean(MaterialBarcodeMapper.class)
                        .selectList(Wrappers.<MaterialBarcode>lambdaQuery()
                                .eq(MaterialBarcode::getCode, barcode).last("limit 1000")).stream()
                        .map(MaterialBarcode::getMaterialId).distinct().toList();
                // 无匹配：用不可能命中的条件返回空集，避免 IN () 语法错误
                wrapper.lambda().in(Material::getId,
                        barcodeMatchedIds.isEmpty() ? List.of(-1L) : barcodeMatchedIds);
            }
            // 按属性取值反查物料：attrValue 为空表示「该属性有值即可」
            if (attrId != null) {
                List<Long> attrMatchedIds = context.getBean(MaterialAttrValueMapper.class)
                        .selectList(Wrappers.<MaterialAttrValue>lambdaQuery()
                                .eq(MaterialAttrValue::getAttrId, attrId)
                                .eq(StringUtils.isNotBlank(attrValue), MaterialAttrValue::getAttrValue, attrValue)
                                .last("limit 1000")).stream()
                        .map(MaterialAttrValue::getMaterialId).distinct().toList();
                wrapper.lambda().in(Material::getId,
                        attrMatchedIds.isEmpty() ? List.of(-1L) : attrMatchedIds);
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
        Material material;
        /** 条码：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<MaterialBarcode> barcodes;
        /** 扩展属性取值：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<MaterialAttrValue> attrValues;
        /** 单位换算行：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<MaterialUnitConversion> unitConversions;
        /** 附件：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<Attachment> attachments;
        /** 需要显式置空的实体属性名（如 categoryId / shelfLifeDays） */
        List<String> updateNullFields;
        /** 特性位：本次开启（与 disableFeatures 一起按库中旧值叠加） */
        Set<Material.Feature> enableFeatures;
        /** 特性位：本次关闭 */
        Set<Material.Feature> disableFeatures;
        /** 由 Controller 从登录上下文注入 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        /** 保存后的物料：只回本次请求涉及且实际变更的子表，其余为 null（需要全量请调 /material/detail） */
        MaterialDTO material;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ResolveBarcodeReq {
        /** 条码值（必填，走 uk(tenant_id, code)） */
        String barcode;
        /** 扫码数量，缺省 1；返回按其折算的基础单位数量 */
        BigDecimal quantity;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ResolveBarcodeDTO {
        /** 条码所属物料（仅主表字段，不含子表） */
        private MaterialDTO material;
        private MaterialBarcode barcode;
        /** 该条码对应的计量单位 */
        private String unitCode;
        /** 1 个 unitCode = factor 基础单位；条码单位即基础单位时为 1 */
        private BigDecimal factor;
        /** 基础单位数量小数位 */
        private Integer decimalPlaces;
        /** 扫码数量（条码单位） */
        private BigDecimal quantity;
        /** 折算成基础单位的数量，已按 decimalPlaces 舍入 */
        private BigDecimal baseQuantity;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MaterialDTO extends Material {
        /** 品牌名称（按 brandId 批量回填，仅展示用） */
        private String brandName;
        private String primaryBarcode;
        private List<MaterialBarcode> barcodes;
        private List<MaterialAttrValue> attrValues;
        private List<MaterialUnitConversion> unitConversions;
        private List<Attachment> attachments;
        /** 变更日志：needLogs 为 true 时装配（倒序） */
        private List<Log> logs;
    }
}
