package io.zz.wms.core.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.domain.Lpn.LpnType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** LPN 只读查询：数量是库存真源，变更只能由 {@link StockService} 通过流水驱动。 */
public interface LpnService {

    IPage<LpnDTO> page(PageReq req);

    List<LpnDTO> list(ListReq req);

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
        LpnType lpnType;
        Long warehouseId;
        Long locationId;
        /** null 表示不过滤；IS_NULL 条件由业务侧按需调用 */
        Long skuId;
        String skuCode;
        String batchNo;
        LocalDate expiryDate;
        @CriteriaField(field = "expiryDate", operator = Operator.LE)
        LocalDate expiryDateBefore;
        @CriteriaField(field = "expiryDate", operator = Operator.GE)
        LocalDate expiryDateAfter;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Lpn, ?>> orderByAsc;

        public QueryWrapper<Lpn> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Lpn.class);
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
    class LpnDTO extends Lpn {
    }
}
