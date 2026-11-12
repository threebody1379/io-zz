package io.zz.infra.seqno.codec;

import io.zz.infra.seqno.entity.SeqnoScene;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 单次渲染的上下文。{@code rendered} 是逐步累积的编码文本，供 ${check} 等段基于前文计算。
 */
@Value
@Builder
public class CodeContext {
    SeqnoScene scene;
    long seq;
    LocalDateTime now;
    Map<String, Object> params;
    StringBuilder rendered;
}
