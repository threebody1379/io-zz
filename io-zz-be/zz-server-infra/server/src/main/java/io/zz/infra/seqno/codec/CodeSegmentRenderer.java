package io.zz.infra.seqno.codec;

import java.util.function.BiFunction;

/**
 * 编码段渲染策略。新增段类型只需注册一个新的 Spring Bean（见 {@code CodeSegmentRenderers}），
 * 模板解析器会自动把它纳入白名单。
 */
public interface CodeSegmentRenderer {

    String type();

    String render(CodeSegment segment, CodeContext context);

    /**
     * 轻量实现，便于用 lambda 注册策略。
     */
    class Simple implements CodeSegmentRenderer {
        private final String type;
        private final BiFunction<CodeSegment, CodeContext, String> fn;

        public Simple(String type, BiFunction<CodeSegment, CodeContext, String> fn) {
            this.type = type;
            this.fn = fn;
        }

        @Override
        public String type() {
            return type;
        }

        @Override
        public String render(CodeSegment segment, CodeContext context) {
            return fn.apply(segment, context);
        }
    }
}
