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
public class ImFavoriteUpsertedPayload implements Serializable {
    private Long tenantId;
    private Long accountId;
    private Long messageId;
    private Boolean favorited;
}
