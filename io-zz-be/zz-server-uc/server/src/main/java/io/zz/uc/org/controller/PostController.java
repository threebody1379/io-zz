package io.zz.uc.org.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.uc.org.entity.Post;
import io.zz.uc.org.service.PostService;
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
import java.util.stream.Collectors;

/**
 * 岗位Controller
 */
@RestController
@RequestMapping("/post")
@RequiredArgsConstructor
public class PostController {
    private final PostService postService;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("statuses", Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()));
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
        Integer priority;
        EnableEnum status;

        public PostService.UpsertReq toReq(WebOperator operator) {
            return PostService.UpsertReq.builder()
                    .post(Post.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .priority(priority)
                            .status(status)
                            .build())
                    .operator(operator)
                    .build();
        }
    }
}
