package io.zz.sns.im.event.inner.payload;

import io.zz.sns.im.entity.MessageDeletion;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImMessageDeletedPayload implements Serializable {
    private Long conversationId;
    private Long accountId;
    private Long messageId;
    private MessageDeletion.DeleteType deleteType;
}
