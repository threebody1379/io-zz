package io.zz.mdm.org.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.org.domain.Post;
import io.zz.mdm.org.service.PostService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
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

/** 岗位主档接口；服务内路径 /post/**，网关前缀 /mdm/**。 */
@RestController
@RequestMapping("/post")
@RequiredArgsConstructor
public class PostController {
    private final PostService postService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<PostService.PostDTO> page(@RequestBody PostService.PageReq req) {
        return postService.page(req);
    }

    @PostMapping("/list")
    public List<PostService.PostDTO> list(@RequestBody PostService.ListReq req) {
        return postService.list(req);
    }

    @PostMapping("/detail")
    public PostService.PostDTO detail(@RequestBody PostService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        if (req.getNeedCategory() == null) {
            req.setNeedCategory(true);
        }
        return postService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public PostService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return postService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        Long categoryId;
        Integer priority;
        EnableEnum status;
        /** 需要显式置空的实体属性名，如 ["categoryId"] */
        List<String> updateNullFields;

        public PostService.UpsertReq toReq(WebOperator operator) {
            return PostService.UpsertReq.builder()
                    .post(Post.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .categoryId(categoryId)
                            .priority(priority)
                            .status(status)
                            .build())
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
