package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 文件类消息公共内容：IMAGE / AUDIO / VIDEO 在此基础上补充各自字段 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FileContent implements IMessageContent {

    /** OSS 对象键 */
    private String fileKey;

    /** 访问地址 */
    private String url;

    /** 预览地址（图片 / 视频封面） */
    private String previewUrl;

    /** 文件名 */
    private String fileName;

    /** 字节数 */
    private Long fileSize;

    /** 上传返回的 md5 */
    private String md5;

    @Override
    public void check() {
        Zssert.checkStringNotEmpty(fileKey, ResultCode.INVALID_PARAMS, "文件消息缺少 fileKey");
        Zssert.checkStringNotEmpty(url, ResultCode.INVALID_PARAMS, "文件消息缺少 url");
    }
}
