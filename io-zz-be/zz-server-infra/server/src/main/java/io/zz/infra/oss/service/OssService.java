package io.zz.infra.oss.service;

import io.zz.infra.oss.api.OssApi;
import io.zz.support.common.web.WebOperator;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Map;
import java.util.Set;

/**
 * 对象存储服务：流上传与按已登记地址（oss_file.url）批量生成可访问（签名）URL。
 * <p>
 * 上传落库 {@code oss_file}（复用 {@link OssFileService#upsert}）；
 * 操作人 {@link WebOperator} 由 HTTP 层解析后传入，服务内部调用无上下文时传 {@code null} 兜底为系统操作。
 */
public interface OssService {

    /**
     * 上传（stream 形式，唯一上传入口；HTTP 文件上传由 Controller 解析为流后调用本方法）。
     * 调用方可携带 {@code fileName / contentType / size} 供落库与桶规则校验。
     */
    OssApi.UploadResp putStreamObject(OssApi.UploadByteReq req, WebOperator operator);

    /**
     * 按 urls 批量生成可访问地址
     */
    Map<String, String> getObjectUrls(Set<String> urls);
}
