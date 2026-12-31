package io.zz.infra.seqno.codec;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 模板解析产物（可缓存）：段列表 + 模板隐含的日期精度 + ${seq} 段的容量参数。
 */
@Value
@Builder
public class CodePattern {
    String template;
    List<CodeSegment> segments;
    DateGranularity granularity;
    /**
     * ${seq} 显式指定的位数；0 表示回退到 CodeArgs.DEFAULT_SEQ_LENGTH
     */
    int seqLength;
    int seqRadix;
}
