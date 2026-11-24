package io.zz.wms.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.wms.core.domain.StockPolicy;
import io.zz.wms.core.service.StockPolicyService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 库存策略接口：只维护安全库存，库存数量以 LPN 为唯一真源。 */
@RestController
@RequestMapping("/stock-policy")
@RequiredArgsConstructor
public class StockPolicyController {
    private final StockPolicyService stockPolicyService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of();
    }

    @PostMapping("/page")
    public IPage<StockPolicyService.StockPolicyDTO> page(@RequestBody StockPolicyService.PageReq req) {
        return stockPolicyService.page(req);
    }

    @PostMapping("/list")
    public List<StockPolicyService.StockPolicyDTO> list(@RequestBody StockPolicyService.ListReq req) {
        return stockPolicyService.list(req);
    }

    @PostMapping("/detail")
    public StockPolicyService.StockPolicyDTO detail(@RequestBody StockPolicyService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return stockPolicyService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public StockPolicyService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return stockPolicyService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        Long warehouseId;
        Long skuId;
        String skuCode;
        String skuName;
        BigDecimal safetyStock;
        String remark;
        Integer version;
        List<String> updateNullFields;

        public StockPolicyService.UpsertReq toReq(WebOperator operator) {
            return StockPolicyService.UpsertReq.builder()
                    .stockPolicy(StockPolicy.builder()
                            .id(id).warehouseId(warehouseId).skuId(skuId)
                            .skuCode(skuCode).skuName(skuName)
                            .safetyStock(safetyStock).remark(remark).version(version)
                            .build())
                    .updateNullFields(updateNullFields)
                    .scene("更新库存策略")
                    .operator(operator)
                    .build();
        }
    }
}
