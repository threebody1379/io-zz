package io.zz.ticket.ticket.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.ticket.ticket.service.TicketCategoryService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 工单分类管理端接口：服务内路径 /category/**，网关前缀 /ticket/**。
 * <p>
 * 分类为租户内树形基础数据：/tree 返回全量树或指定 root 的祖先链/子树；
 * /upsert 编辑时支持变更上级分类，后端负责防环与子树 idPath 级联刷新。
 * /web-options 的 categories 供工单/类型/SLA 下拉使用，code 为分类 ID。
 */
@RestController
@RequestMapping("/category")
@RequiredArgsConstructor
public class TicketCategoryController {

    private final TicketCategoryService ticketCategoryService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> categories = ticketCategoryService.list(
                        TicketCategoryService.ListReq.builder()
                                .status(EnableEnum.ENABLE)
                                .limitSize(1000)
                                .build())
                .stream()
                .sorted(Comparator
                        .comparing(TicketCategoryService.TicketCategoryDTO::getPriority,
                                Comparator.nullsLast(Comparator.<Integer>naturalOrder()))
                        .thenComparing(TicketCategoryService.TicketCategoryDTO::getId))
                .map(e -> WebOption.builder().code(e.getId()).name(e.getName()).build())
                .toList();
        return Map.of("statuses", statuses, "categories", categories);
    }

    @PostMapping("/page")
    public IPage<TicketCategoryService.TicketCategoryDTO> page(
            @RequestBody TicketCategoryService.PageReq req) {
        return ticketCategoryService.page(req);
    }

    @PostMapping("/list")
    public List<TicketCategoryService.TicketCategoryDTO> list(
            @RequestBody TicketCategoryService.ListReq req) {
        return ticketCategoryService.list(req);
    }

    @PostMapping("/detail")
    public TicketCategoryService.TicketCategoryDTO detail(
            @RequestBody TicketCategoryService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return ticketCategoryService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/tree")
    public List<TicketCategoryService.TicketCategoryTreeNodeDTO> tree(
            @RequestBody TicketCategoryService.TreeReq req) {
        return ticketCategoryService.tree(req);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody TicketCategoryService.StatReq req) {
        return ticketCategoryService.stat(req);
    }

    @PostMapping("/upsert")
    public TicketCategoryService.UpsertDTO upsert(
            @RequestBody @Validated UpsertReq req, WebOperator operator) {
        return ticketCategoryService.upsert(req.toReq(operator));
    }

    /** HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型 */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        /** 上级分类ID，不传/为空表示顶级分类 */
        Long parentId;
        /** 显示顺序（升序） */
        Integer priority;
        EnableEnum status;

        public TicketCategoryService.UpsertReq toReq(WebOperator operator) {
            return TicketCategoryService.UpsertReq.builder()
                    .category(io.zz.ticket.ticket.entity.TicketCategory.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .parentId(parentId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .scene("更新工单分类")
                    .operator(operator)
                    .build();
        }
    }
}
