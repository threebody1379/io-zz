package io.zz.flow.instance.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.flow.instance.service.InstanceCcService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 流程抄送记录接口：抄送我的查询。
 * <p>
 * 抄送记录由服务端在流程流经抄送节点后自动生成，本接口只读；
 * 「抄送我的」由前端传 ccPersonId = 当前登录人员ID，needInstance=true 返回申请单摘要。
 */
@RestController
@RequestMapping("/instance-cc")
@RequiredArgsConstructor
public class InstanceCcController {
    private final InstanceCcService instanceCcService;

    @PostMapping("/page")
    public IPage<InstanceCcService.InstanceCcDTO> page(
            @RequestBody InstanceCcService.PageReq req) {
        return instanceCcService.page(req);
    }

    @PostMapping("/list")
    public List<InstanceCcService.InstanceCcDTO> list(
            @RequestBody InstanceCcService.ListReq req) {
        return instanceCcService.list(req);
    }

    @PostMapping("/detail")
    public InstanceCcService.InstanceCcDTO detail(
            @RequestBody InstanceCcService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return instanceCcService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody InstanceCcService.StatReq req) {
        return instanceCcService.stat(req);
    }
}
