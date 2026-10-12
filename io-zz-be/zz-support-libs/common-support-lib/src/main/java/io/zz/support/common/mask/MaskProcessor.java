package io.zz.support.common.mask;

import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

public interface MaskProcessor {

    char MASK_CHAR = '*';

    MaskType.MaskResult process(String raw, Context context);

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class Context {
        private int prefixPlain;
        private int suffixPlain;

        public int getRequirePlainLength() {
            return prefixPlain + suffixPlain;
        }

        public static Context of(MaskType.Property property) {
            return new Context(property.getPrefixPlain(), property.getSuffixPlain());
        }

        public void ensure() {
            Zssert.isTrue(prefixPlain >= 0 && suffixPlain >= 0, "Mask配置错误");
        }
    }
}
