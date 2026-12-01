package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 文本消息内容：表情沿用 box-im 的 [微笑] 占位符，不单独建类型 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TextContent implements IMessageContent {

    /** 文本正文 */
    private String text;

    @Override
    public void check() {
        Zssert.checkStringNotEmpty(text, ResultCode.INVALID_PARAMS, "文本消息内容不能为空");
    }
}
