package io.zz.infra.sms.event.inner.payload;

import io.zz.infra.sms.service.SmsMsgService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.beans.BeanUtils;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SmsMsgUpsertedPayload implements Serializable {

    private SmsMsgService.SmsMsgDTO newValue;
    private SmsMsgService.SmsMsgDTO oldValue;

    public static SmsMsgUpsertedPayload of(SmsMsgService.SmsMsgDTO newValue, SmsMsgService.SmsMsgDTO oldValue) {
        return SmsMsgUpsertedPayload.builder()
                .newValue(simple(newValue))
                .oldValue(simple(oldValue))
                .build();
    }

    private static SmsMsgService.SmsMsgDTO simple(SmsMsgService.SmsMsgDTO msg) {
        if (msg == null) {
            return null;
        }
        SmsMsgService.SmsMsgDTO dto = new SmsMsgService.SmsMsgDTO();
        BeanUtils.copyProperties(msg, dto);
        return dto;
    }
}
