package io.zz.support.cloud.clients.impl;

import io.zz.support.common.cloud.OssClient;

/**
 * {@link OssClient} 默认实现：把 {@link #putByteObject} 收敛为统一的
 * {@link OssConsumer#putStream} 写入请求，transport 由 CloudConfig 注入
 * （实际以 JSON 字节体的方式打到 {@code lb://infra-server/oss/byte/upload}）。
 */
public class OssClientImpl implements OssClient {
    private final OssConsumer ossConsumer;

    public OssClientImpl(OssConsumer ossConsumer) {
        this.ossConsumer = ossConsumer;
    }

    @Override
    public UploadResp putByteObject(UploadStreamReq req) {
        return ossConsumer.putStream(req);
    }
}
