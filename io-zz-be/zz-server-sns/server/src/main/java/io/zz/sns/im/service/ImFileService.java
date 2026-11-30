package io.zz.sns.im.service;

import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 内部 IM 文件：复用 infra 的 OssApi，消息表只存 fileKey / url 元信息。
 */
public interface ImFileService {

    FileDTO upload(UploadReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UploadReq {
        String fileName;
        String contentType;
        byte[] bytes;
        String bizNo;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FileDTO {
        String fileKey;
        String url;
        String previewUrl;
        String md5;
        String fileName;
        Long fileSize;
    }
}
