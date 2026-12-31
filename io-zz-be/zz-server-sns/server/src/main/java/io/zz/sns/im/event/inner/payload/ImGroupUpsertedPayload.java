package io.zz.sns.im.event.inner.payload;

import io.zz.sns.im.service.ImGroupService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImGroupUpsertedPayload implements Serializable {
    private ImGroupService.GroupDTO newValue;
    /** 群成员变更事件携带本次新增 / 移除 / 被禁言成员；群主档变更时为空 */
    private List<Long> memberIds;
    /** 需要落库为 SYSTEM 消息的会话与提示；仅成员变更类事件填写 */
    private Long conversationId;
    private String tip;
    private Long tenantId;
    private Long operatorId;
    private String operatorName;
}
