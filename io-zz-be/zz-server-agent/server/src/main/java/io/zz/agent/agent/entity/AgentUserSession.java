package io.zz.agent.agent.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 账号-智能体会话关联：记录 IAM 账号在某个智能体下的聊天会话（thread）。
 * 与 agent 为子表关系；同一账号对同一智能体可有多条会话（不同 threadId）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "agent_user_session", autoResultMap = true)
public class AgentUserSession extends InsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属智能体 {@link AgentDsl#getId()}
     */
    private Long agentId;

    /**
     * 所属账号 ID（iam_account.id；登录上下文 {@code ZzAccount#getAccountId()} / {@code WebOperator#getOperatorId()}）
     */
    private Long accountId;

    /**
     * 会话 id（对话框架 threadId，通常为 UUID；同一账号对同一智能体可有多条）
     */
    private String threadId;

    /**
     * 会话名称（对话标题），供会话列表展示，可后续重命名
     */
    private String title;
}
