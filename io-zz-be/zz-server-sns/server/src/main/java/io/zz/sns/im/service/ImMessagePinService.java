package io.zz.sns.im.service;

import io.zz.sns.im.entity.ImMessagePin;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.wrapper.CriteriaField;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 内部 IM 消息置顶：按账号隔离，每人可对会话内消息单独置顶 */
public interface ImMessagePinService {

    /** 置顶列表，按置顶时间倒序；传 conversationId 时只看该会话 */
    List<ImMessagePin> list(ListReq req);

    /** 置顶 / 取消置顶（幂等切换），返回切换后是否置顶 */
    boolean toggle(ToggleReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long conversationId;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ToggleReq {
        Long messageId;
        WebOperator operator;
    }
}
