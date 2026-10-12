package io.zz.infra.oss.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum OssEventCode implements IEventCode {
    OSS_PROVIDER_UPSERTED("oss-provider-upserted", "对象存储服务商变更"),
    OSS_PROVIDER_BUCKET_UPSERTED("oss-provider-bucket-upserted", "对象存储桶变更"),
    OSS_FILE_UPSERTED("oss-file-upserted", "对象存储文件变更"),
    ;

    private final String eventName;
    private final String desc;
}
