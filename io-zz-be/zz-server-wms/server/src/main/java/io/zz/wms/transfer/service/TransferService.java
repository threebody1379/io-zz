package io.zz.wms.transfer.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.transfer.domain.TransferItem;
import io.zz.wms.transfer.domain.TransferOrder;
import io.zz.wms.transfer.domain.TransferOrder.TransferStatus;
import io.zz.wms.transfer.domain.TransferOrder.TransferType;
import io.zz.wms.transfer.processor.TransferProcessor;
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
 * 调拨单服务：头表与计划明细 CRUD + 统一动作分发，业务编排在 {@link TransferProcessor} 中。
 * <p>
 * 薄单据模式：明细只记计划与发运 / 收货作业进度，库存真源在 LPN，执行明细在 append-only 的
 * stock_record（source_type = TRANSFER）。shippedQty / receivedQty 仅用于展示与进度对账，
 * 禁止用于库存分配 / 扣减 / 冻结判断。
 */
public interface TransferService {

    IPage<TransferOrderDTO> page(PageReq req);

    List<TransferOrderDTO> list(ListReq req);

    /** 创建 / 修改单据头与计划明细（仅 CREATED 可编辑）。 */
    UpsertDTO upsert(UpsertReq req);

    /** 统一动作入口：按 Action 取处理器（同事务），处理器异常表达失败。 */
    TransferProcessor.ProcessResult process(ProcessReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        TransferType transferType;
        TransferStatus status;
        Long fromWarehouseId;
        Long toWarehouseId;
        String sourceOrderNo;

        @CriteriaField(ignore = true)
        Boolean needItems;
        /** 是否装配执行流水（source_type = TRANSFER + source_id = 单据 id） */
        @CriteriaField(ignore = true)
        Boolean needRecords;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<TransferOrder, ?>> orderByAsc;

        public QueryWrapper<TransferOrder> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, TransferOrder.class);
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
        TransferOrder order;
        /** 计划明细；不传表示不改明细 */
        List<TransferItem> items;
        /** 需要物理移除的明细 id（仅未发运行） */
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
        TransferOrderDTO order;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        TransferProcessor.Action action;
        /** 入口按该 id 预加载调拨单 */
        Long orderId;
        /** 动作参数：请求体原样传入，处理器按需解析自己的 Param */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class TransferOrderDTO extends TransferOrder {
        List<TransferItem> items;
        List<StockRecord> stockRecords;
    }
}
