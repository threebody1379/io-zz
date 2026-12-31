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
public class ImConversationSettingUpsertedPayload implements Serializable {
    private Long conversationId;
    private Long accountId;
    private Boolean muted;
    private Boolean pinned;
    private Boolean blocked;
    private String remark;
}
