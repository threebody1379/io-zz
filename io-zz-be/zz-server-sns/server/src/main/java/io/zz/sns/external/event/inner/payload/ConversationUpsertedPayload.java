package io.zz.sns.external.event.inner.payload;

import io.zz.sns.external.service.ConversationService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 私信会话变更事件体。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationUpsertedPayload implements Serializable {
    private ConversationService.ConversationDTO newValue;
    private ConversationService.ConversationDTO oldValue;
}
