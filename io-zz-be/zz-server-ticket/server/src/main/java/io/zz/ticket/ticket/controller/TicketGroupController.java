package io.zz.ticket.ticket.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.ticket.ticket.entity.TicketGroup;
import io.zz.ticket.ticket.entity.TicketGroupItem;
import io.zz.ticket.ticket.service.TicketGroupService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/group")
@RequiredArgsConstructor
public class TicketGroupController {
    private final TicketGroupService ticketGroupService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> features = Arrays.stream(TicketGroup.Feature.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("features", features);
    }

    @PostMapping("/page")
    public IPage<TicketGroupService.GroupDTO> page(@RequestBody TicketGroupService.PageReq req) {
        return ticketGroupService.page(req);
    }

    @PostMapping("/list")
    public List<TicketGroupService.GroupDTO> list(@RequestBody TicketGroupService.ListReq req) {
        return ticketGroupService.list(req);
    }

    @PostMapping("/detail")
    public TicketGroupService.GroupDTO detail(@RequestBody TicketGroupService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedMembers(true);
        return ticketGroupService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public TicketGroupService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return ticketGroupService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody TicketGroupService.StatReq req) {
        return ticketGroupService.stat(req);
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long orgId;
        String orgName;
        EnableEnum status;
        /** 成员全量覆盖：传 null 不改成员；传空集合清空；传集合替换 */
        List<TicketGroupItem> items;
        Set<TicketGroup.Feature> enabledFeatures;
        Set<TicketGroup.Feature> disabledFeatures;

        public TicketGroupService.UpsertReq toReq(WebOperator operator) {
            return TicketGroupService.UpsertReq.builder()
                    .group(TicketGroup.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .orgId(orgId)
                            .orgName(orgName)
                            .status(status)
                            .build())
                    .items(items)
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新班组")
                    .operator(operator)
                    .build();
        }
    }
}
