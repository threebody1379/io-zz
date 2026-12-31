package io.zz.infra.seqno.codec;

import lombok.Builder;
import lombok.Value;

/**
 * 编码段：模板被解析为有序段列表，由 {@link CodeSegmentRenderer} 按 type 分派渲染。
 */
@Value
@Builder
public class CodeSegment {

    public static final String TYPE_CONST = "const";

    /**
     * 段类型：const / date / seq / param / code / prefix / check / random
     */
    String type;

    /**
     * const 段的字面文本；占位符段为 null
     */
    String text;

    /**
     * 占位符参数原文（type 之后 ':' 之后的全部内容，可为空；允许含 ':'，如日期格式）
     */
    String arg;
}
