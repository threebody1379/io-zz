package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 链接卡片消息内容 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LinkContent implements IMessageContent {

    /** 仅允许 http(s) */
    private String url;

    /** 链接标题 */
    private String title;
    /** 链接摘要描述 */
    private String description;

    @Override
    public void check() {
        Zssert.checkStringNotEmpty(url, ResultCode.INVALID_PARAMS, "链接消息缺少 url");
        Zssert.isTrue(url.startsWith("http://") || url.startsWith("https://"),
                ResultCode.INVALID_PARAMS, "链接消息的 url 必须是 http(s) 地址");
    }
}
