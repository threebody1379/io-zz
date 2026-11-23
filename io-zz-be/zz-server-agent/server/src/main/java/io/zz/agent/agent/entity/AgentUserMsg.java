package io.zz.agent.agent.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.agent.agent.message.AgentMessage;
import io.zz.agent.agent.message.data.ReferenceContent;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;

/**
 * 用户会话消息（子表，主表为 {@link AgentUserSession}）：对话过程中旁路落库的消息流水，
 * 用于恢复 / 展示聊天记录。
 * <p>
 * 只做旁路记录，<b>不参与模型上下文</b>——上下文仍由框架 checkpoint saver（{@code saver_type}）负责。
 * <p>
 * 存储结构与 {@link AgentMessage} 一一对齐（{@code role / threadId / agent 元信息 / msgs}），
 * 历史记录可直接按 AgentMessage 渲染，与实时输出保持一致。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "agent_user_msg", autoResultMap = true)
public class AgentUserMsg extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属会话 {@link AgentUserSession#getId()}
     * <p>
     * 消息归属（agentId / accountId / threadId）全部由会话承载，这里不冗余存储；
     * 按智能体 / 账号 / thread 查消息时，先取 sessionIds 再按 {@code sessionIds} 过滤即可。
     */
    private Long sessionId;

    /**
     * 消息角色（= {@code AgentMessage.role}）：user / assistant / tool / system
     */
    private String role;

    /**
     * 对话线程 id（= {@code AgentMessage.threadId}）
     */
    private String threadId;

    /**
     * 归属智能体编码（= {@code AgentMessage.agent.agentCode}）
     */
    private String agentCode;

    /**
     * 归属智能体形态（= {@code AgentMessage.agent.type}）
     */
    private AgentDsl.Type agentType;

    /**
     * 产出该消息的节点输出键（= {@code AgentMessage.agent.outputKey}），用于按 agent 隔离 / 折叠
     */
    private String outputKey;

    /**
     * 最终输出键（= {@code AgentMessage.agent.finalOutputKey}），前端据此决定展示哪个 agent 的输出
     */
    private String finalOutputKey;

    /**
     * 消息体（= {@code AgentMessage.msgs}），JSON 存储，结构与实时输出完全一致。
     * <p>
     * 文本 / 工具 / 多模态分片都在这里；多模态只存对象存储引用，二进制不入库。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<AgentMessage.Msg> msgs;

    /**
     * 本轮回答命中的知识库引用（{@code AgentMessage.Type#rag_reference}），JSON 存储。
     * <p>
     * 由 {@code RAGAgentHook} 召回成功后经对话侧回填，只挂在产出最终答案的那条助手消息上；
     * 与实时下发的 {@code rag_reference} 片段同源，历史回看可直接据此渲染引用来源。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private List<ReferenceContent.RagReference> ragReferences;

    /**
     * 特性位：不用 boolean 字段堆砌，统一 feature + BitMask。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        HAS_MEDIA(1L << 0, "含多模态"),
        ;

        private final long mask;
        private final String desc;
    }
}
