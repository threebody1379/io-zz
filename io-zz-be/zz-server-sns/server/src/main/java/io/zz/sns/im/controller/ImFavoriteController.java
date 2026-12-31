package io.zz.sns.im.controller;

import io.zz.sns.im.entity.ImFavorite;
import io.zz.sns.im.service.ImFavoriteService;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/im/favorite")
@RequiredArgsConstructor
public class ImFavoriteController {

    private final ImFavoriteService favoriteService;

    @PostMapping("/list")
    public List<ImFavorite> list(@RequestBody ListReq req, WebOperator operator) {
        return favoriteService.list(req.toReq(operator));
    }

    /** 收藏 / 取消收藏，返回切换后的状态 */
    @PostMapping("/toggle")
    public Boolean toggle(@RequestBody ToggleReq req, WebOperator operator) {
        return favoriteService.toggle(req.toReq(operator));
    }

    @Data
    static class ListReq {
        Long id;
        Long messageId;
        Integer limitSize;

        ImFavoriteService.ListReq toReq(WebOperator operator) {
            return ImFavoriteService.ListReq.builder()
                    .id(id)
                    .messageId(messageId)
                    .limitSize(limitSize)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ToggleReq {
        Long messageId;

        ImFavoriteService.ToggleReq toReq(WebOperator operator) {
            return ImFavoriteService.ToggleReq.builder()
                    .messageId(messageId)
                    .operator(operator)
                    .build();
        }
    }
}
