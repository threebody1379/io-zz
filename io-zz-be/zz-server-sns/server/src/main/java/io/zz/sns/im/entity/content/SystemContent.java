package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 系统提示内容，仅服务端生成 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SystemContent implements IMessageContent {

    /** 系统提示文案 */
    private String tip;

    @Override
    public void check() {
        Zssert.checkStringNotEmpty(tip, ResultCode.INVALID_PARAMS, "系统提示内容不能为空");
    }
}
