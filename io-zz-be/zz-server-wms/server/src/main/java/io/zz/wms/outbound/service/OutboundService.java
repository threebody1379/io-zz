package io.zz.wms.outbound.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.outbound.domain.CheckTask;
import io.zz.wms.outbound.domain.OutboundItem;
import io.zz.wms.outbound.domain.OutboundOrder;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundStatus;
import io.zz.wms.outbound.domain.OutboundOrder.OutboundType;
import io.zz.wms.outbound.domain.PickTask;
import io.zz.wms.outbound.processor.OutboundProcessor;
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
 * 出库单服务：单据 CRUD + 统一动作分发，业务编排在 {@link OutboundProcessor} 中。
 * <p>
 * 薄单据模式：头表只记单据级与发货信息，明细只记计划与拣货 / 复核作业进度。
 * 库存真源在 LPN，分配 / 释放 / 发货分别由 append-only 的 stock_record
 * （ORDER_RESERVE / ORDER_RELEASE / ORDER_SHIP，source_type = OUTBOUND）承载；
 * pickedQty / checkedQty 仅用于展示与进度对账，禁止用于库存分配或扣减判断。
 */
public interface OutboundService {

    IPage<OutboundOrderDTO> page(PageReq req);

    List<OutboundOrderDTO> list(ListReq req);

    /** 创建 / 修改单据头与计划明细（仅 CREATED 可编辑）。 */
    UpsertDTO upsert(UpsertReq req);

    /** 统一动作入口：按 Action 取处理器（同事务），处理器异常表达失败。 */
    OutboundProcessor.ProcessResult process(ProcessReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        OutboundType outboundType;
        OutboundStatus status;
        Long warehouseId;
        String sourceOrderNo;
        String receiverType;
        Long receiverId;
        Long waveId;

        @CriteriaField(ignore = true)
        Boolean needItems;
        /** 是否装配拣货任务 */
        @CriteriaField(ignore = true)
        Boolean needPickTasks;
        /** 是否装配复核任务 */
        @CriteriaField(ignore = true)
        Boolean needCheckTasks;
        /** 是否装配执行流水（source_type = OUTBOUND + source_id = 单据 id） */
        @CriteriaField(ignore = true)
        Boolean needRecords;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<OutboundOrder, ?>> orderByAsc;

        public QueryWrapper<OutboundOrder> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, OutboundOrder.class);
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
        OutboundOrder order;
        /** 计划明细；不传表示不改明细 */
        List<OutboundItem> items;
        /** 需要物理移除的明细 id（仅未拣货行） */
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
        OutboundOrderDTO order;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        OutboundProcessor.Action action;
        /** 入口按该 id 预加载出库单 */
        Long orderId;
        /** 动作参数：请求体原样传入，处理器按需解析自己的 Param */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class OutboundOrderDTO extends OutboundOrder {
        List<OutboundItem> items;
        List<PickTask> pickTasks;
        List<CheckTask> checkTasks;
        List<StockRecord> stockRecords;
    }
}
