package io.zz.sns.external.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.service.FanService;
import io.zz.sns.external.service.FanSyncSupport;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 粉丝档案接口：只读查询 + 平台同步，不提供手工新增 / 修改。
 * 写操作的操作人由 WebOperatorResolver 注入，不放进请求体。
 */
@RestController
@RequestMapping("/fan")
@RequiredArgsConstructor
public class FanController {
    private final FanService fanService;
    private final FanSyncSupport fanSyncSupport;

    @PostMapping("/page")
    public IPage<FanService.FanDTO> page(@RequestBody FanService.PageReq req) {
        return fanService.page(req);
    }

    @PostMapping("/list")
    public List<FanService.FanDTO> list(@RequestBody FanService.ListReq req) {
        return fanService.list(req);
    }

    @PostMapping("/detail")
    public FanService.FanDTO detail(@RequestBody FanService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return fanService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/sync")
    public FanSyncSupport.SyncFansDTO sync(@RequestBody SyncReq req, WebOperator operator) {
        return fanSyncSupport.syncFans(req.toReq(operator));
    }

    @Data
    static class SyncReq {
        Long accountId;
        String cursor;
        Integer size;

        public FanSyncSupport.SyncFansReq toReq(WebOperator operator) {
            return FanSyncSupport.SyncFansReq.builder()
                    .accountId(accountId)
                    .cursor(cursor)
                    .size(size)
                    .operator(operator)
                    .build();
        }
    }
}
