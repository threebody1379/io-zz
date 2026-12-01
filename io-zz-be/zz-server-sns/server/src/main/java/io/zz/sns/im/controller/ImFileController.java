package io.zz.sns.im.controller;

import io.zz.sns.im.service.ImFileService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/im/file")
@RequiredArgsConstructor
public class ImFileController {

    private final ImFileService fileService;

    @PostMapping("/upload")
    public ImFileService.FileDTO upload(@RequestBody UploadReq req, WebOperator operator) {
        return fileService.upload(req.toReq(operator));
    }

    /** 文件类消息下载：按消息鉴权后回传字节流，浏览器按附件保存 */
    @GetMapping("/download")
    public ResponseEntity<byte[]> download(@RequestParam("messageId") Long messageId,
                                           WebOperator operator) {
        Zssert.notNull(messageId, ResultCode.INVALID_PARAMS, "消息ID不能为空");
        ImFileService.DownloadResp resp = fileService.download(
                ImFileService.DownloadReq.builder().messageId(messageId).operator(operator).build());
        String encodedName = URLEncoder.encode(resp.getFileName(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + encodedName + "\"; filename*=UTF-8''" + encodedName)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(resp.getBytes());
    }

    @Data
    static class UploadReq {
        String fileName;
        String contentType;
        byte[] bytes;
        String bizNo;

        ImFileService.UploadReq toReq(WebOperator operator) {
            return ImFileService.UploadReq.builder()
                    .fileName(fileName)
                    .contentType(contentType)
                    .bytes(bytes)
                    .bizNo(bizNo)
                    .operator(operator)
                    .build();
        }
    }
}
