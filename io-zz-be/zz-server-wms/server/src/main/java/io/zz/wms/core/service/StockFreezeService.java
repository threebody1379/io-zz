package io.zz.wms.core.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.wms.core.domain.StockFreeze;
import io.zz.wms.core.domain.StockFreeze.FreezeStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/** 冻结单只读查询：创建与部分解冻由 {@link StockService} 在库存事务内驱动。 */
public interface StockFreezeService {

    IPage<StockFreezeDTO> page(PageReq req);

    List<StockFreezeDTO> list(ListReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        Long lpnId;
        Long warehouseId;
        Long locationId;
        Long skuId;
        FreezeStatus status;
        String relatedOrderNo;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<StockFreeze, ?>> orderByAsc;

        public QueryWrapper<StockFreeze> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, StockFreeze.class);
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
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class StockFreezeDTO extends StockFreeze {
    }
}
