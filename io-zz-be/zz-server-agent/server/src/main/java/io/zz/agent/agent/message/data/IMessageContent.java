package io.zz.agent.agent.message.data;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * 消息体内容（{@code AgentMessage.Msg.content}）的多态载体。
 * <p>
 * 用 Jackson 的 <b>DEDUCTION</b> 推导子类型：序列化时不额外写类型字段（实时 SSE 结构不变），
 * 反序列化时按字段集合推断具体实现——因此落库的 {@code msgs} JSON 能原样读回。
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.DEDUCTION)
@JsonSubTypes({
        @JsonSubTypes.Type(TextContent.class),
        @JsonSubTypes.Type(ToolContent.class),
        @JsonSubTypes.Type(MediaContent.class),
        @JsonSubTypes.Type(ReferenceContent.class),
})
public interface IMessageContent {
}
