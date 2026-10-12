package io.zz.infra.email.event.inner.payload;

import io.zz.infra.email.entity.EmailLog;
import io.zz.infra.email.service.EmailLogService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.util.CollectionUtils;

import java.io.Serializable;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailLogUpsertedPayload implements Serializable {
    private EmailLogService.EmailLogDTO newValue;
    private EmailLogService.EmailLogDTO oldValue;

    public static EmailLogUpsertedPayload of(EmailLogService.EmailLogDTO newValue, EmailLogService.EmailLogDTO oldValue) {
        return EmailLogUpsertedPayload.builder()
                .newValue(simple(newValue))
                .oldValue(simple(oldValue))
                .build();
    }

    private static EmailLogService.EmailLogDTO simple(EmailLogService.EmailLogDTO log) {
        if (log == null) {
            return null;
        }
        EmailLogService.EmailLogDTO dto = new EmailLogService.EmailLogDTO();
        BeanUtils.copyProperties(log, dto);
        if (!CollectionUtils.isEmpty(dto.getAttachments())) {
            List<EmailLog.Attachment> simpleAttachments = dto.getAttachments().stream().map(e -> EmailLog.Attachment.builder()
                            .fileName(e.getFileName())
                            .build())
                    .toList();
            dto.setAttachments(simpleAttachments);
        }
        return dto;
    }

}
