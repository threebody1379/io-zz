package io.zz.sns.im.event.inner.payload;

import io.zz.sns.im.service.ImMessageService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImMessageRecalledPayload implements Serializable {
    private ImMessageService.MessageDTO newValue;
    private Long recallOf;
}
