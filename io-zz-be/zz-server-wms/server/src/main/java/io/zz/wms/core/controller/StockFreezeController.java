package io.zz.wms.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOption;
import io.zz.wms.core.domain.StockFreeze.FreezeStatus;
import io.zz.wms.core.service.StockFreezeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 冻结单只读接口：冻结 / 解冻统一走 {@code /stock/**}。 */
@RestController
@RequestMapping("/stock-freeze")
@RequiredArgsConstructor
public class StockFreezeController {
    private final StockFreezeService stockFreezeService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of("statuses", Arrays.stream(FreezeStatus.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<StockFreezeService.StockFreezeDTO> page(@RequestBody StockFreezeService.PageReq req) {
        return stockFreezeService.page(req);
    }

    @PostMapping("/list")
    public List<StockFreezeService.StockFreezeDTO> list(@RequestBody StockFreezeService.ListReq req) {
        return stockFreezeService.list(req);
    }

    @PostMapping("/detail")
    public StockFreezeService.StockFreezeDTO detail(@RequestBody StockFreezeService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return stockFreezeService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }
}
