package io.zz.iam.app.event.inner.payload;

import io.zz.iam.app.service.AppService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 应用变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppUpsertedPayload implements Serializable {
    private AppService.AppDTO newValue;
    private AppService.AppDTO oldValue;
}
