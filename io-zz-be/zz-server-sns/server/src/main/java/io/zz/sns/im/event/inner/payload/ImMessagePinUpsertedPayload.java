package io.zz.sns.im.event.inner.payload;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImMessagePinUpsertedPayload implements Serializable {
    private Long tenantId;
    private Long accountId;
    private Long conversationId;
    private Long messageId;
    private Boolean pinned;
}
