package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 撤回提示内容，仅服务端生成 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RecallContent implements IMessageContent {

    /** 被撤回的原消息 id */
    private Long recallOf;

    /** 撤回提示文案 */
    private String tip;

    @Override
    public void check() {
        Zssert.notNull(recallOf, ResultCode.INVALID_PARAMS, "撤回目标消息不能为空");
        Zssert.checkStringNotEmpty(tip, ResultCode.INVALID_PARAMS, "撤回提示不能为空");
    }
}
