package io.zz.infra.oss.controller;

import io.zz.infra.oss.api.OssApi;
import io.zz.infra.oss.service.OssService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * OssApi 契约的 server 端落地实现。
 * 只做 HTTP 适配：注入 {@link OssService} 完成上传 / 签名；
 * 操作人与客户端信息（ip/os）由登录上下文与当前请求解析后传入。
 */
@RestController
@RequestMapping("/oss")
@RequiredArgsConstructor
public class OssController implements OssApi {

    private final OssService ossService;

    @Override
    @PostMapping(value = "/byte/upload")
    public UploadResp putByteObject(@RequestBody UploadByteReq req) {
        WebOperator operator = ZzContext.getAccountOpt().map(ZzAccount::toOperator).orElse(WebOperator.SYS);
        return ossService.putStreamObject(req, operator);
    }

    @Override
    @PostMapping(value = "/file/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadResp putFileObject(UploadFileReq req) {
        // HTTP 层解析 multipart 文件为流，再走唯一上传入口 OssService#putStreamObject
        Zssert.checkNonNull(req.getFile(), "上传文件不能为空");
        WebOperator operator = ZzContext.getAccountOpt().map(ZzAccount::toOperator).orElse(WebOperator.SYS);
        try (InputStream in = req.getFile().getInputStream()) {
            return ossService.putStreamObject(UploadByteReq.builder()
                    .bucketAlias(req.getBucketAlias())
                    .providerType(req.getProviderType())
                    .needPreviewUrl(req.getNeedPreviewUrl())
                    .fileName(req.getFile().getOriginalFilename())
                    .contentType(req.getFile().getContentType())
                    .fileSize(req.getFile().getSize())
                    .bytes(in.readAllBytes())
                    .bizType(req.getBizType())
                    .bizNo(req.getBizNo())
                    .build(), operator);
        } catch (IOException e) {
            throw ResultCode.RUNTIME_EXCEPTION.toException("读取文件错误");
        }
    }

    @Override
    @PostMapping("/get-urls")
    public Map<String, String> getObjectUrls(@RequestBody GetUrlsReq req) {
        return ossService.getObjectUrls(req.getUrls());
    }
}
