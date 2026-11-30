package io.zz.sns.im.controller;

import io.zz.sns.im.service.ImFileService;
import io.zz.support.common.web.WebOperator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/im/file")
@RequiredArgsConstructor
public class ImFileController {

    private final ImFileService fileService;

    @PostMapping("/upload")
    public ImFileService.FileDTO upload(@RequestBody UploadReq req, WebOperator operator) {
        return fileService.upload(req.toReq(operator));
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
