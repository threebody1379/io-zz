package io.zz.support.common.mask.processor;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.mask.MaskProcessor;
import io.zz.support.common.mask.MaskType;
import org.apache.commons.lang3.StringUtils;

/**
 * 只对@前面mask, 小于三位, 保留1位, 否则保留3位
 */
public class EmailProcessor extends CommonProcessor implements MaskProcessor {
    private static final String AT = "@";

    @Override
    public MaskType.MaskResult process(String raw, Context context) {
        String username = StringUtils.substringAfter(raw, AT);
        Zssert.checkStringNotEmpty(username, "邮箱格式错误");
        int usernameLength = StringUtils.length(username);
        int prefixPlain = context.getPrefixPlain();
        MaskType.MaskResult process = super.process(username, Context.builder()
                .prefixPlain(usernameLength > prefixPlain ? prefixPlain : 1)
                .build());

        return MaskType.MaskResult.builder()
                .masked(process.getMasked() + StringUtils.repeat(MASK_CHAR, raw.length() - usernameLength))
                .plainPrefix(StringUtils.left(username, prefixPlain))
                .build();
    }
}
