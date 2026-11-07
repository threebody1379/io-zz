package io.zz.ecs.wms.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.wms.entity.Inventory;
import io.zz.ecs.wms.entity.StockRecord.StockBizType;
import io.zz.ecs.wms.processor.InventoryProcessor;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 商品库存台账查询与维护。
 * <p>
 * 按 (仓库, SKU) 维度记录库存，code 唯一；名称冗余便于列表展示。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface InventoryService {

    IPage<InventoryDTO> page(PageReq pageReq);

    List<InventoryDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 库存交易入口：行锁加载台账 -> 幂等校验 -> 按 Action 分发处理器，
     * 处理器负责数量变更与流水落库，整体在一个事务内。
     * 数量一律只能经此入口变更，upsert 不允许直接改数量（参考 member.account）。
     */
    InventoryProcessor.ProcessResult process(ProcessReq req);

    /**
     * 批量库存交易：依次执行单笔交易（process），整体一个事务，任一子交易失败整体回滚。
     * 典型场景：一个订单含多个 SKU，逐行占用/扣减，要么全成要么全回滚。
     */
    List<InventoryProcessor.ProcessResult> processBatch(List<ProcessReq> reqs);

    /**
     * 原子变更库存数量，返回变更前后快照（供处理器写流水）。
     * 调用方必须已持有库存行锁（process 入口统一加锁）。
     */
    QtyDTO applyQty(Long inventoryId, ApplyQtyParam param);

    /**
     * 若不存在则按 (仓库, SKU) 预建库存台账（数量 0，带回填仓库/SKU 冗余信息）。
     * 供手动「记录变动」或订单联动在无台账时自动建账，避免变动因台账缺失而失败。
     */
    void ensureInventory(Long warehouseId, Long skuId, WebOperator operator);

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

        String code;
        Long skuId;
        String skuCode;
        // skuName 模糊查询：前端按名称搜索
        @CriteriaField(field = "skuName", operator = Operator.LIKE)
        String skuNameLike;
        Long warehouseId;
        // warehouseName 模糊查询
        @CriteriaField(field = "warehouseName", operator = Operator.LIKE)
        String warehouseNameLike;
        EnableEnum status;

        // 低于安全库存（需自定义条件，忽略默认映射，由 impl 处理）
        @CriteriaField(ignore = true)
        Boolean belowSafetyStock;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Inventory, Long>> orderByAsc;

        public QueryWrapper<Inventory> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Inventory.class);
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
        Inventory inventory;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        InventoryDTO inventory;
    }

    /**
     * 库存交易请求。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        /** 库存台账ID（与 warehouseId+skuId 二选一，id 优先） */
        Long id;
        Long warehouseId;
        Long skuId;
        /** 交易动作（决定台账如何变动、分发到哪个处理器） */
        InventoryProcessor.Action action;
        /** 业务类型（流水记录用，通常与 action 同名） */
        StockBizType bizType;
        /** 业务单号（幂等校验用，如订单号） */
        String bizNo;
        /** 变动数量（正数；ADJUST 允许负数表示盘点扣减） */
        BigDecimal qty;
        String summary;
        String remark;
        WebOperator operator;
    }

    /**
     * 数量原子变更参数。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ApplyQtyParam {
        private Action action;
        private BigDecimal qty;

        @Getter
        @AllArgsConstructor
        public enum Action {
            /** 可用 +、总量 +（采购/退货入库） */
            PURCHASE_IN("采购入库"),
            /** 可用 +、总量 +（退货入库，与采购入库同效） */
            RETURN_IN("退货入库"),
            /** 可用 -、锁定 +（下单占用） */
            ORDER_RESERVE("下单占用"),
            /** 锁定 -、可用 +（取消释放） */
            ORDER_RELEASE("取消释放"),
            /** 锁定 -、总量 -（发货出库） */
            ORDER_SHIP("发货出库"),
            /** 可用 +、总量 +（盘点调整，qty 可正可负） */
            ADJUST("盘点调整"),
            ;
            private final String desc;
        }
    }

    /**
     * 数量变更前后快照。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class QtyDTO {
        private QtySnapshot oldValue;
        private QtySnapshot newValue;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class QtySnapshot {
        private BigDecimal available;
        private BigDecimal locked;
        private BigDecimal total;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class InventoryDTO extends Inventory {
    }
}
