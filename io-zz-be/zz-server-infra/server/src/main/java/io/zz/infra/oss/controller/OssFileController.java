package io.zz.infra.oss.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.oss.entity.OssFile;
import io.zz.infra.oss.service.OssFileService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/oss/file")
@RequiredArgsConstructor
public class OssFileController {
    private final OssFileService ossFileService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> fileTypes = Arrays.stream(OssFile.FileType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("fileTypes", fileTypes);
    }

    @PostMapping("/page")
    public IPage<OssFileService.OssFileDTO> page(@RequestBody OssFileService.PageReq req) {
        return ossFileService.page(req);
    }

    @PostMapping("/list")
    public List<OssFileService.OssFileDTO> list(@RequestBody OssFileService.ListReq req) {
        return ossFileService.list(req);
    }

    @PostMapping("/detail")
    public OssFileService.OssFileDTO detail(@RequestBody OssFileService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return ossFileService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public OssFileService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return ossFileService.upsert(req.toReq(operator));
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     * 正常文件记录由上传流程创建，此入口用于管理/运维侧登记与修正。
     */
    @Data
    static class UpsertReq {
        Long id;
        String fileKey;
        Long providerId;
        Long bucketId;
        String name;
        String suffix;
        OssFile.FileType fileType;
        String mime;
        Long size;
        String md5;
        String url;
        String bizType;
        String bizNo;
        LocalDateTime uploadTime;

        public OssFileService.UpsertReq toReq(WebOperator operator) {
            return OssFileService.UpsertReq.builder()
                    .file(OssFile.builder()
                            .id(id)
                            .fileKey(fileKey)
                            .providerId(providerId)
                            .bucketId(bucketId)
                            .name(name)
                            .suffix(suffix)
                            .fileType(fileType)
                            .mime(mime)
                            .size(size)
                            .md5(md5)
                            .url(url)
                            .bizType(bizType)
                            .bizNo(bizNo)
                            .uploadTime(uploadTime)
                            .build())
                    .scene("更新对象存储文件")
                    .operator(operator)
                    .build();
        }
    }
}
