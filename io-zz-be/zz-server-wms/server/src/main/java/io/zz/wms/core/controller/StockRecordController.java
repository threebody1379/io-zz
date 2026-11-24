package io.zz.wms.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOption;
import io.zz.wms.core.domain.StockRecord.Direction;
import io.zz.wms.core.domain.StockRecord.SourceType;
import io.zz.wms.core.domain.StockRecord.StockBizType;
import io.zz.wms.core.service.StockRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 库存流水只读接口：append-only，没有 upsert 入口。 */
@RestController
@RequestMapping("/stock-record")
@RequiredArgsConstructor
public class StockRecordController {
    private final StockRecordService stockRecordService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of(
                "bizTypes", Arrays.stream(StockBizType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "directions", Arrays.stream(Direction.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList(),
                "sourceTypes", Arrays.stream(SourceType.values())
                        .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<StockRecordService.StockRecordDTO> page(@RequestBody StockRecordService.PageReq req) {
        return stockRecordService.page(req);
    }

    @PostMapping("/list")
    public List<StockRecordService.StockRecordDTO> list(@RequestBody StockRecordService.ListReq req) {
        return stockRecordService.list(req);
    }

    @PostMapping("/detail")
    public StockRecordService.StockRecordDTO detail(@RequestBody StockRecordService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return stockRecordService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }
}
