package io.zz.sns.im.controller;

import io.zz.sns.im.entity.ImMessagePin;
import io.zz.sns.im.service.ImMessagePinService;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/im/message/pin")
@RequiredArgsConstructor
public class ImMessagePinController {

    private final ImMessagePinService pinService;

    @PostMapping("/list")
    public List<ImMessagePin> list(@RequestBody ListReq req, WebOperator operator) {
        return pinService.list(req.toReq(operator));
    }

    /** 置顶 / 取消置顶，返回切换后是否置顶 */
    @PostMapping("/toggle")
    public Boolean toggle(@RequestBody ToggleReq req, WebOperator operator) {
        return pinService.toggle(req.toReq(operator));
    }

    @Data
    static class ListReq {
        Long conversationId;
        Integer limitSize;

        ImMessagePinService.ListReq toReq(WebOperator operator) {
            return ImMessagePinService.ListReq.builder()
                    .conversationId(conversationId)
                    .limitSize(limitSize)
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ToggleReq {
        Long messageId;

        ImMessagePinService.ToggleReq toReq(WebOperator operator) {
            return ImMessagePinService.ToggleReq.builder()
                    .messageId(messageId)
                    .operator(operator)
                    .build();
        }
    }
}
