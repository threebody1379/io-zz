package io.zz.infra.oss.event.inner.payload;

import io.zz.infra.oss.service.OssProviderBucketService;
import lombok.*;

import java.io.Serializable;

/**
 * 事件体：必须 implements Serializable，四件套注解缺一不可（反序列化依赖无参构造）。
 * 约定携带 newValue / oldValue，便于消费方做变更判断。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OssProviderBucketUpsertedPayload implements Serializable {
    private OssProviderBucketService.OssProviderBucketDTO newValue;
    private OssProviderBucketService.OssProviderBucketDTO oldValue;
}
