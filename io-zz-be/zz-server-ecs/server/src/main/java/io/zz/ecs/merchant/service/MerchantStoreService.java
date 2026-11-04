package io.zz.ecs.merchant.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.merchant.entity.MerchantAttachment;
import io.zz.ecs.merchant.entity.MerchantStore;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 门店档案维护（一商户多门店）。经营属性、附件与线下支付门店号都在本模块。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface MerchantStoreService {

    IPage<MerchantStoreDTO> page(PageReq pageReq);

    List<MerchantStoreDTO> list(ListReq listReq);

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
        // 同名等值(EQ)查询不加注解
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        /** 归属商户ID */
        Long merchantId;
        @CriteriaField(field = "merchant_id", operator = Operator.IN)
        Set<Long> merchantIds;
        /** 门店编码（支付渠道门店号） */
        String code;
        // 名称模糊匹配
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        EnableEnum status;
        Long orgId;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Boolean needAttachments;
        @CriteriaField(ignore = true)
        Boolean needMerchant;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<MerchantStore, Long>> orderByAsc;

        public QueryWrapper<MerchantStore> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MerchantStore.class);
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

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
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
        MerchantStore store;
        /**
         * 门店附件全量覆盖：null 表示不修改，空列表表示清空
         */
        List<MerchantAttachment> attachments;

        Set<MerchantStore.Feature> enableFeatures;
        Set<MerchantStore.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        MerchantStoreDTO store;
    }

    @Data
    @SuperBuilder
    // 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MerchantStoreDTO extends MerchantStore {
        /** 门店附件（门头图 / 门店环境等，refType = STORE，refId = 门店ID） */
        private List<MerchantAttachment> attachments;

        /** 归属商户名称（needMerchant=true 时按 merchantId 批量回查，非落库字段） */
        private String merchantName;

        public Set<MerchantStore.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(MerchantStore.Feature.values(), getFeature());
        }
    }
}
