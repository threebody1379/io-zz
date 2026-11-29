package io.zz.sns.external.event.inner.payload;

import io.zz.sns.external.service.MessageService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 消息 append-only 写入事件体，没有 oldValue。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MessageInsertedPayload implements Serializable {
    private MessageService.MessageDTO newValue;
}
