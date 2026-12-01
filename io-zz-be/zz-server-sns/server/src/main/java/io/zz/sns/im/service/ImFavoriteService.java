package io.zz.sns.im.service;

import io.zz.sns.im.entity.ImFavorite;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.wrapper.CriteriaField;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 内部 IM 收藏：按当前账号隔离，收藏时保存消息快照 */
public interface ImFavoriteService {

    /** 当前账号收藏列表，按收藏时间倒序 */
    List<ImFavorite> list(ListReq req);

    /** 收藏 / 取消收藏（幂等切换），返回切换后是否处于收藏状态 */
    boolean toggle(ToggleReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        Long messageId;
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
