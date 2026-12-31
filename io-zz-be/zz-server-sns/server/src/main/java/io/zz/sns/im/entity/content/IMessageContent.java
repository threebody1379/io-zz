package io.zz.sns.im.entity.content;

/**
 * 内部 IM 消息内容标记接口：每种 {@link io.zz.sns.im.entity.Message.MsgType}
 * 对应一个实现类，由 {@code MsgType#getContentClass()} 映射，按类型反序列化并校验。
 */
public interface IMessageContent {

    /** 校验该类型的必填字段与取值范围，不合法直接抛业务异常 */
    void check();
}
