package io.zz.support.common.mask.processor;

import com.google.common.base.Strings;
import io.zz.support.common.mask.MaskProcessor;
import io.zz.support.common.mask.MaskType;
import org.apache.commons.lang3.StringUtils;

public class CommonProcessor implements MaskProcessor {

    public static final CommonProcessor COMMON = new CommonProcessor();

    @Override
    public MaskType.MaskResult process(String raw, Context context) {
        if (Strings.isNullOrEmpty(raw)) {
            return MaskType.MaskResult.builder()
                    .masked(raw)
                    .build();
        }
        //总长度小于 明文前缀长度  如: 要求前面明文5位, 实际只有3为 直接返回5位mask
        if (raw.length() < context.getPrefixPlain()) {
            return MaskType.MaskResult.builder()
                    .masked(StringUtils.repeat(MASK_CHAR, context.getPrefixPlain()))
                    .build();
        }

        String prefixPlain = StringUtils.left(raw, context.getPrefixPlain());
        //总长度小于 明文前缀长度+密文后缀  如: 要求前面明文5位, 后面3位, 实际只有6为 直接返回5位明文+一位密文
        int requirePlainLength = context.getRequirePlainLength();
        if (raw.length() < requirePlainLength) {
            return MaskType.MaskResult.builder()
                    .masked(StringUtils.rightPad(prefixPlain, requirePlainLength, MASK_CHAR))
                    .plainPrefix(prefixPlain)
                    .build();
        }

        String suffixPlain = StringUtils.right(raw, context.getSuffixPlain());

        int maskLength = requirePlainLength - context.getPrefixPlain() - context.getSuffixPlain();
        return MaskType.MaskResult.builder()
                .masked(prefixPlain + StringUtils.repeat(MASK_CHAR, maskLength) + suffixPlain)
                .plainPrefix(prefixPlain)
                .plainSuffix(suffixPlain)
                .build();
    }
}
