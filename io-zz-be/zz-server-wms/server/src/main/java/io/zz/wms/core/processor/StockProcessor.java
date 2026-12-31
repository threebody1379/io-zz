package io.zz.wms.core.processor;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.processor.impl.AdjustProcessor;
import io.zz.wms.core.processor.impl.FreezeProcessor;
import io.zz.wms.core.processor.impl.MoveProcessor;
import io.zz.wms.core.processor.impl.OrderReleaseProcessor;
import io.zz.wms.core.processor.impl.OrderReserveProcessor;
import io.zz.wms.core.processor.impl.OrderShipProcessor;
import io.zz.wms.core.processor.impl.PutawayProcessor;
import io.zz.wms.core.processor.impl.ReceiveProcessor;
import io.zz.wms.core.processor.impl.TransferShipProcessor;
import io.zz.wms.core.processor.impl.UnfreezeProcessor;
import io.zz.wms.core.service.LpnService;
import io.zz.wms.core.service.StockFreezeService;
import io.zz.wms.core.service.StockRecordService;
import io.zz.wms.core.service.StockService;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.Optional;

/**
 * 库存动作处理器：每个 Action 一个 {@code @Component}，由 {@link StockService#process} 按 Action 分发。
 * <p>
 * 统一约定（与 TicketProcessor 同构）：
 * <ul>
 *     <li>入口校验请求并按 {@link Action#isLoadLpn()} 预加载 LPN；</li>
 *     <li>所有处理器共用 {@link ProcessContext}，整体运行在 process 的事务内；</li>
 *     <li>动作参数由处理器自己声明 Param 并解析（{@link ProcessContext#params(Class)}）；</li>
 *     <li>数量写库统一回调 {@link StockService#applyQty}，处理器负责流水与事件；</li>
 *     <li>处理器抛异常表达失败，{@code success=false} 由入口统一转业务异常。</li>
 * </ul>
 */
public interface StockProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        private Action action;
        /** 入口预加载的当前 LPN（RECEIVE / UNFREEZE 不加载） */
        private Lpn lpn;
        /** 动作参数：请求体原样传入 */
        private Map<String, Object> params;
        private WebOperator operator;

        public void check() {
            Zssert.checkNonNull(action, "处理动作不能为空");
            Zssert.checkNonNull(operator, "操作人不能为空");
        }

        public Lpn requireLpn() {
            Zssert.checkNonNull(lpn, "LPN 不能为空");
            return lpn;
        }

        /** 解析本动作参数：只声明自己需要的字段，多余字段自动忽略。 */
        public <T> T params(Class<T> type) {
            return JsonUtil.convert(Optional.ofNullable(params).orElse(Map.of()), type);
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        RECEIVE("首次收货", ReceiveProcessor.class, false),
        PUTAWAY("上架", PutawayProcessor.class, true),
        MOVE("库位转移", MoveProcessor.class, true),
        ORDER_RESERVE("订单占用", OrderReserveProcessor.class, true),
        ORDER_RELEASE("订单释放", OrderReleaseProcessor.class, true),
        ORDER_SHIP("销售出库", OrderShipProcessor.class, true),
        TRANSFER_SHIP("调拨发运", TransferShipProcessor.class, true),
        ADJUST("盘点调整", AdjustProcessor.class, true),
        FREEZE("冻结", FreezeProcessor.class, true),
        UNFREEZE("解冻", UnfreezeProcessor.class, false),
        ;

        private final String desc;
        private final Class<? extends StockProcessor> processor;
        /** 入口是否按 lpnId 预加载 LPN */
        private final boolean loadLpn;
    }

    /** 动作统一返回；各动作结果放 data，HTTP 端点通过 data(Class) 取强类型值。 */
    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final Boolean success;
        private final String msg;
        private final Object data;

        public static ProcessResult success(Object data) {
            return ProcessResult.builder().success(true).data(data).build();
        }

        public static ProcessResult fail(String msg) {
            return ProcessResult.builder().success(false).msg(msg).build();
        }

        public <T> T data(Class<T> type) {
            Zssert.checkNonNull(type, "结果类型不能为空");
            return type.isInstance(data) ? type.cast(data) : JsonUtil.convert(data, type);
        }
    }

    /** 库存变更端点统一出参：LPN 最新态、冻结单（如有）、库存流水。 */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    class ChangeDTO {
        private LpnService.LpnDTO lpn;
        private StockFreezeService.StockFreezeDTO freeze;
        private StockRecordService.StockRecordDTO stockRecord;
    }

    /** 调拨发运出参：同一动作同时返回调出仓扣减与调入仓在途 LPN 两端结果。 */
    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    class TransferDTO {
        private LpnService.LpnDTO sourceLpn;
        private LpnService.LpnDTO targetLpn;
        private StockRecordService.StockRecordDTO sourceRecord;
        private StockRecordService.StockRecordDTO targetRecord;
    }
}
