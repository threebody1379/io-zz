package io.zz.wms.core.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/** 库存流水：append-only；内部写入也走 upsert 并在写入后发事件，但 id 非空（更新）直接拒绝。 */
public interface StockRecordService {

    IPage<StockRecordDTO> page(PageReq req);

    List<StockRecordDTO> list(ListReq req);

    /** 唯一写入口：仅支持新增；流水一旦写入不允许修改，传入 id 时抛“不支持更新”。 */
    UpsertDTO upsert(UpsertReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        StockRecord stockRecord;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        StockRecordDTO stockRecord;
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
        Long warehouseId;
        Long locationId;
        Long targetLocationId;
        Long lpnId;
        String lpnCode;
        String batchNo;
        Long skuId;
        StockBizType bizType;
        Direction direction;
        SourceType sourceType;
        Long sourceId;
        Long sourceItemId;
        Long freezeId;
        String relatedOrderNo;
        @CriteriaField(field = "createTime", operator = Operator.GE)
        LocalDateTime createTimeAfter;
        @CriteriaField(field = "createTime", operator = Operator.LE)
        LocalDateTime createTimeBefore;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<StockRecord, ?>> orderByAsc;

        public QueryWrapper<StockRecord> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, StockRecord.class);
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
    class StockRecordDTO extends StockRecord {
    }
}
