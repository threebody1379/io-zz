package io.zz.wms.core.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOption;
import io.zz.wms.core.domain.Lpn.LpnType;
import io.zz.wms.core.service.LpnService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** LPN 只读接口：数量变更统一走 {@code /stock/**}。 */
@RestController
@RequestMapping("/lpn")
@RequiredArgsConstructor
public class LpnController {
    private final LpnService lpnService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        return Map.of("lpnTypes", Arrays.stream(LpnType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList());
    }

    @PostMapping("/page")
    public IPage<LpnService.LpnDTO> page(@RequestBody LpnService.PageReq req) {
        return lpnService.page(req);
    }

    @PostMapping("/list")
    public List<LpnService.LpnDTO> list(@RequestBody LpnService.ListReq req) {
        return lpnService.list(req);
    }

    @PostMapping("/detail")
    public LpnService.LpnDTO detail(@RequestBody LpnService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return lpnService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }
}
