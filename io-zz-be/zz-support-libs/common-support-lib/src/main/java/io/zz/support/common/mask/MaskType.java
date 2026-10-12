package io.zz.support.common.mask;

import io.zz.support.common.exception.Zssert;
import io.zz.support.common.mask.processor.CommonProcessor;
import io.zz.support.common.mask.processor.EmailProcessor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

/**
 * 定义需要生成mask的数据类型及其mask规则配置
 */
@Getter
public enum MaskType {
    NONE(Property.builder()
            .processor((raw, context) -> MaskResult.builder().masked(raw).build())
            .build(), "不处理"),
    GENERAL(Property.builder()
            .processor(CommonProcessor.COMMON)
            .build(), "通用"),
    REAL_NAME(Property.builder()
            .processor(CommonProcessor.COMMON)
            .prefixPlain(1)
            .build(), "姓名"),
    EMAIL(Property.builder()
            .processor(new EmailProcessor())
            .prefixPlain(3)
            .build(), "邮箱账号"),
    ADDR(Property.builder()
            .processor(CommonProcessor.COMMON)
            .prefixPlain(3)
            .build(), "个人详细地址"),
    BANK_CARD(Property.builder()
            .processor(CommonProcessor.COMMON)
            .prefixPlain(3)
            .suffixPlain(3)
            .build(), "银行卡号"),
    ID_CARD(Property.builder()
            .processor(CommonProcessor.COMMON)
            .prefixPlain(3)
            .suffixPlain(3)
            .build(), "身份证号码"),
    MOBILE(Property.builder()
            .processor(CommonProcessor.COMMON)
            .prefixPlain(3)
            .suffixPlain(4)
            .build(), "手机号码"),
    TAXPAYER_NO(Property.builder()
            .processor(CommonProcessor.COMMON)
            .prefixPlain(3)
            .suffixPlain(3)
            .build(), "纳税人号码"),
    ;

    private final Property property;
    private final String desc;

    MaskType(Property property, String desc) {
        this.property = property;
        this.desc = desc;
        property.ensure();
    }

    public MaskResult mask(String raw) {
        return getProperty().getProcessor().process(raw, MaskProcessor.Context.of(property));
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Property {
        private MaskProcessor processor;
        private int prefixPlain;
        private int suffixPlain;

        public void ensure() {
            Zssert.isTrue(prefixPlain >= 0 && suffixPlain >= 0, "Mask配置错误");
        }
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MaskResult{
        String masked;
        @Builder.Default
        String plainPrefix = StringUtils.EMPTY;
        @Builder.Default
        String plainSuffix = StringUtils.EMPTY;
    }
}
