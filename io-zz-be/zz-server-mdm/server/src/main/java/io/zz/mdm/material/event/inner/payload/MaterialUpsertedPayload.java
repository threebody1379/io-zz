package io.zz.mdm.material.event.inner.payload;

import io.zz.mdm.material.service.MaterialService;
import lombok.*;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaterialUpsertedPayload implements Serializable {
    private MaterialService.MaterialDTO newValue;
    private MaterialService.MaterialDTO oldValue;
}
