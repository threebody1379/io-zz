package io.zz.sns.external.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.service.ApiLogService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 第三方平台调用日志查询接口；append-only，不提供 upsert / delete。
 */
@RestController
@RequestMapping("/api-log")
@RequiredArgsConstructor
public class ApiLogController {
    private final ApiLogService apiLogService;

    @PostMapping("/page")
    public IPage<ApiLogService.ApiLogDTO> page(@RequestBody ApiLogService.PageReq req) {
        return apiLogService.page(req);
    }

    @PostMapping("/list")
    public List<ApiLogService.ApiLogDTO> list(@RequestBody ApiLogService.ListReq req) {
        return apiLogService.list(req);
    }

    @PostMapping("/detail")
    public ApiLogService.ApiLogDTO detail(@RequestBody ApiLogService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return apiLogService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }
}
