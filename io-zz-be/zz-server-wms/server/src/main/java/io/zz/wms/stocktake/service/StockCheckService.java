package io.zz.wms.stocktake.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.stocktake.domain.StockCheck;
import io.zz.wms.stocktake.domain.StockCheck.StockCheckStatus;
import io.zz.wms.stocktake.domain.StockCheckItem;
import io.zz.wms.stocktake.processor.StockCheckProcessor;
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
 * 盘点单服务：单据 CRUD + 实时差异查询 + 统一动作分发，作业编排在 {@link StockCheckProcessor} 中。
 * <p>
 * 薄单据模式：账面数量按 LPN 实时查询、不落快照；差异确认后由 core 的 ADJUST 流水变更库存，
 * 盘点单与明细只记录作业结果，不维护库存余额。
 */
public interface StockCheckService {

    IPage<StockCheckDTO> page(PageReq req);

    List<StockCheckDTO> list(ListReq req);

    /** 创建 / 修改盘点单（仅 CREATED 可编辑）。 */
    UpsertDTO upsert(UpsertReq req);

    /** 实时差异：bookQty 取 LPN.totalQty，实盘取 recheckQty（无复盘时取 actualQty）。 */
    List<ItemDiffDTO> diff(Long checkId);

    /** 统一动作入口：按 Action 取处理器（同事务），处理器异常表达失败。 */
    StockCheckProcessor.ProcessResult process(ProcessReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        StockCheck.CheckType checkType;
        StockCheck.ScopeType scopeType;
        Long scopeId;
        Long warehouseId;
        StockCheckStatus status;
        Boolean recheckFlag;

        @CriteriaField(ignore = true)
        Boolean needItems;
        /** 是否装配差异调整流水（source_type = STOCK_CHECK + source_id = 盘点单 id） */
        @CriteriaField(ignore = true)
        Boolean needRecords;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<StockCheck, ?>> orderByAsc;

        public QueryWrapper<StockCheck> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, StockCheck.class);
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
        StockCheck check;
        /** 手工维护的盘点明细；不传表示不改明细 */
        List<StockCheckItem> items;
        Set<Long> removedItemIds;
        List<String> updateNullFields;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        StockCheckDTO check;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        StockCheckProcessor.Action action;
        /** 入口按该 id 预加载盘点单 */
        Long checkId;
        /** 动作参数：请求体原样传入，处理器按需解析自己的 Param */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class StockCheckDTO extends StockCheck {
        List<StockCheckItem> items;
        List<StockRecord> stockRecords;
    }

    /** 实时差异行：bookQty / diffQty 均为派生值，仅返回不落库。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ItemDiffDTO {
        Long checkId;
        Long itemId;
        Integer lineNo;
        Long locationId;
        String locationCode;
        Long lpnId;
        String lpnCode;
        Long skuId;
        String skuCode;
        String skuName;
        /** 账面数量：LPN.totalQty，实时查询 */
        BigDecimal bookQty;
        BigDecimal actualQty;
        BigDecimal recheckQty;
        /** 最终实盘数量：有复盘取复盘值，否则取实盘值 */
        BigDecimal physicalQty;
        /** 差异 = 最终实盘 - 账面，正数盘盈、负数盘亏 */
        BigDecimal diffQty;
        /** 调账时用于 LPN version CAS */
        Integer lpnVersion;
    }
}
