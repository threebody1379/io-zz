package io.zz.ecs.wms.processor;

import io.zz.ecs.wms.entity.Inventory;
import io.zz.ecs.wms.entity.StockRecord.StockBizType;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.*;

import java.math.BigDecimal;

/**
 * 库存处理器（参考 member.account.processor.MemberAccountProcessor）。
 * <p>
 * 每个 Action 一个 {@code @Component}，由 InventoryService.process 按 Action 的 beanName 分发。
 * 数量变更统一走 InventoryService.applyQty（原子 SQL），流水由处理器落库。
 * 所有处理器运行在 process 的事务内，库存行已加 for update 行锁，故处理器内的余额校验是安全的。
 */
public interface InventoryProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        /** 交易流水号（process 入口统一生成） */
        private String transNo;
        /** 已加行锁的库存台账 */
        private Inventory inventory;
        /** 交易动作 */
        private Action action;
        /** 变动数量（恒为正数；ADJUST 允许负数表示盘点扣减） */
        private BigDecimal qty;
        /** 业务类型（流水记录用，通常与 action 同名） */
        private StockBizType bizType;
        /** 业务单号（幂等校验用，如订单号） */
        private String bizNo;
        /** 摘要 */
        private String summary;
        /** 备注 */
        private String remark;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(qty, "变动数量不能为空");
            Zssert.isTrue(action == Action.ADJUST || qty.signum() > 0, "变动数量必须大于0");
            Zssert.checkNonNull(inventory, "库存台账不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        PURCHASE_IN("采购入库", "purchaseInProcessor"),
        RETURN_IN("退货入库", "returnInProcessor"),
        ORDER_RESERVE("下单占用", "orderReserveProcessor"),
        ORDER_RELEASE("取消释放", "orderReleaseProcessor"),
        ORDER_SHIP("发货出库", "orderShipProcessor"),
        ADJUST("盘点调整", "adjustProcessor"),
        ;

        private final String desc;
        private final String beanName;
    }

    @Getter
    @Builder
    @AllArgsConstructor
    class ProcessResult {
        private final String transNo;
        private final Long inventoryId;
        private final Object context;

        @Builder.Default
        private final Boolean success = Boolean.TRUE;

        public static ProcessResult success(String transNo, Long inventoryId, Object context) {
            return ProcessResult.builder()
                    .transNo(transNo)
                    .inventoryId(inventoryId)
                    .context(context)
                    .success(true)
                    .build();
        }
    }
}
