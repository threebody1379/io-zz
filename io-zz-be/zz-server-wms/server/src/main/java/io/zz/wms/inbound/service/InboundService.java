package io.zz.wms.inbound.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.wms.core.domain.StockRecord;
import io.zz.wms.inbound.domain.InboundItem;
import io.zz.wms.inbound.domain.InboundOrder;
import io.zz.wms.inbound.domain.InboundOrder.InboundStatus;
import io.zz.wms.inbound.domain.InboundOrder.InboundType;
import io.zz.wms.inbound.domain.InboundOrder.PartnerType;
import io.zz.wms.inbound.domain.InboundOrder.SourceOrderType;
import io.zz.wms.inbound.processor.InboundProcessor;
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
 * 入库单服务：单据 CRUD + 统一动作分发，业务编排在 {@link InboundProcessor} 中。
 * <p>
 * 薄单据模式：头表只记单据级信息，明细只记计划与实收作业进度。库存真源在 LPN，
 * 执行明细在 append-only 的 stock_record（source_type = INBOUND）；receivedQty
 * 仅用于列表展示与进度对账，禁止用于库存分配 / 扣减 / 冻结判断。
 */
public interface InboundService {

    IPage<InboundOrderDTO> page(PageReq req);

    List<InboundOrderDTO> list(ListReq req);

    /** 创建 / 修改单据头与计划明细（仅 CREATED / ARRIVED 可编辑）。 */
    UpsertDTO upsert(UpsertReq req);

    /** 统一动作入口：按 Action 取处理器（同事务），处理器异常表达失败。 */
    InboundProcessor.ProcessResult process(ProcessReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        InboundType inboundType;
        InboundStatus status;
        Long warehouseId;
        SourceOrderType sourceOrderType;
        String sourceOrderNo;
        PartnerType partnerType;
        Long partnerId;

        @CriteriaField(ignore = true)
        Boolean needItems;
        /** 是否装配执行流水（source_type = INBOUND + source_id = 单据 id） */
        @CriteriaField(ignore = true)
        Boolean needRecords;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<InboundOrder, ?>> orderByAsc;

        public QueryWrapper<InboundOrder> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, InboundOrder.class);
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
        InboundOrder order;
        /** 计划明细；不传表示不改明细 */
        List<InboundItem> items;
        /** 需要物理移除的明细 id（仅未收货行） */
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
        InboundOrderDTO order;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        InboundProcessor.Action action;
        /** 入口按该 id 预加载入库单 */
        Long orderId;
        /** 动作参数：请求体原样传入，处理器按需解析自己的 Param */
        Map<String, Object> params;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class InboundOrderDTO extends InboundOrder {
        List<InboundItem> items;
        List<StockRecord> stockRecords;
    }
}
