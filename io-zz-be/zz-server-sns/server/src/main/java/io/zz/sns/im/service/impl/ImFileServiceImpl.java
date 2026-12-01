package io.zz.sns.im.service.impl;

import io.zz.infra.oss.api.OssApi;
import io.zz.sns.im.ImProperties;
import io.zz.sns.im.entity.Message;
import io.zz.sns.im.entity.content.FileContent;
import io.zz.sns.im.service.ImFileService;
import io.zz.sns.im.service.ImMessageService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ImFileServiceImpl implements ImFileService {

    private static final String BIZ_TYPE = "chat";

    private final OssApi ossApi;
    private final ImProperties properties;
    private final ImMessageService messageService;

    @Override
    public FileDTO upload(UploadReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "上传请求不能为空");
        Zssert.checkStringNotEmpty(req.getFileName(), ResultCode.INVALID_PARAMS, "文件名不能为空");
        Zssert.notNull(req.getBytes(), ResultCode.INVALID_PARAMS, "文件内容不能为空");
        Zssert.isTrue(req.getBytes().length <= properties.getMaxUploadBytes(),
                ResultCode.INVALID_PARAMS, "文件超过大小限制");
        List<String> allowed = properties.getAllowedContentTypes();
        if (allowed != null && !allowed.isEmpty() && req.getContentType() != null) {
            Zssert.isTrue(allowed.stream().anyMatch(prefix -> req.getContentType().startsWith(prefix)),
                    ResultCode.INVALID_PARAMS, "不支持的文件类型");
        }

        OssApi.UploadResp resp = ossApi.putByteObject(OssApi.UploadByteReq.builder()
                .bytes(req.getBytes())
                .fileName(req.getFileName())
                .contentType(req.getContentType())
                .fileSize((long) req.getBytes().length)
                .bizType(BIZ_TYPE)
                .bizNo(req.getBizNo())
                .needPreviewUrl(true)
                .build());

        return FileDTO.builder()
                .fileKey(resp.getFileKey())
                .url(resp.getUrl())
                .previewUrl(resp.getPreviewUrl())
                .md5(resp.getMd5())
                .fileName(req.getFileName())
                .fileSize((long) req.getBytes().length)
                .build();
    }

    @Override
    public DownloadResp download(DownloadReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "下载请求不能为空");
        ImMessageService.MessageDTO message = messageService.requireAccessible(
                req.getMessageId(), req.getOperator());
        Message.MsgType type = message.getMessageType();
        Zssert.isTrue(type == Message.MsgType.FILE || type == Message.MsgType.IMAGE
                        || type == Message.MsgType.AUDIO || type == Message.MsgType.VIDEO,
                ResultCode.INVALID_PARAMS, "该消息不是文件类消息");
        FileContent content = message.typedContent() instanceof FileContent file ? file : null;
        Zssert.notNull(content, ResultCode.INVALID_PARAMS, "文件内容为空");
        Zssert.checkStringNotEmpty(content.getUrl(), ResultCode.INVALID_PARAMS, "文件地址为空");

        String fileName = org.apache.commons.lang3.StringUtils.defaultIfBlank(
                content.getFileName(), "file-" + message.getId());
        return DownloadResp.builder()
                .bytes(ossApi.download(content.getUrl()))
                .fileName(fileName)
                .build();
    }
}
