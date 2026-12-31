package io.zz.sns.im.service;

import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collection;
import java.util.Map;

/**
 * 内部 IM 每会话每账号的本地设置：免打扰 / 置顶 / 黑名单 / 备注。
 * 与会话主档隔离，双方设置互不影响；单聊与群聊共用本表，黑名单与备注仅对单聊有效。
 */
public interface ImConversationSettingService {

    SettingDTO get(Long conversationId, Long accountId);

    Map<Long, SettingDTO> mapByConversationIds(Collection<Long> conversationIds, Long accountId);

    boolean isBlocked(Long conversationId, Long accountId);

    /** 仅传需要变更的字段；remark 传空串表示清除备注 */
    SettingDTO upsert(UpsertReq req, WebOperator operator);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SettingDTO {
        Long conversationId;
        Boolean muted;
        Boolean pinned;
        Boolean blocked;
        String remark;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Long conversationId;
        Boolean muted;
        Boolean pinned;
        Boolean blocked;
        String remark;
        WebOperator operator;
    }
}
