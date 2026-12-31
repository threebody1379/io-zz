package io.zz.agent.agent.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.agent.entity.AgentUserSession;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 账号-智能体会话关联（只关联 IAM 账号，不关联人员主数据）。
 */
public interface AgentUserSessionService {

    IPage<AgentUserSessionDTO> page(PageReq pageReq);

    List<AgentUserSessionDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 取会话：已存在（命中 LoadingCache，不会回表）直接返回，不存在则按 (agentId, accountId, threadId) 创建。
     * <p>
     * 首次发起对话时用；已存在的会话<b>不回写标题</b>，{@code title} 只在创建时生效
     * （长度截取与表情符处理由实现内完成）。
     */
    AgentUserSessionDTO getOrCreate(GetOrCreateReq getOrCreateReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GetOrCreateReq {
        Long agentId;
        /** IAM 账号 ID（iam_account.id） */
        Long accountId;
        String threadId;

        /**
         * 标题来源：首条用户消息，创建时由实现内截取
         */
        String title;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        Long agentId;

        @CriteriaField(field = "agent_id", operator = Operator.IN)
        Set<Long> agentIds;

        /** IAM 账号 ID（iam_account.id） */
        Long accountId;

        @CriteriaField(field = "account_id", operator = Operator.IN)
        Set<Long> accountIds;

        String threadId;

        @CriteriaField(field = "thread_id", operator = Operator.IN)
        Set<String> threadIds;

        /**
         * 是否装配智能体
         */
        @CriteriaField(ignore = true)
        Boolean needAgent;

        /**
         * 是否装配会话消息（按 id 正序，即对话顺序）
         */
        @CriteriaField(ignore = true)
        Boolean needMsg;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<AgentUserSession, ?>> orderByAsc;

        public QueryWrapper<AgentUserSession> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, AgentUserSession.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;

        @CriteriaField(ignore = true)
        Integer pageSize;

        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        AgentUserSession session;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AgentUserSessionDTO session;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AgentUserSessionDTO extends AgentUserSession {
        /**
         * 智能体（needAgent = true 时装配）
         */
        private AgentDslService.AgentDslDTO agent;

        /**
         * 会话消息（needMsg = true 时装配，按 id 正序即对话顺序）
         */
        private List<AgentUserMsgService.AgentUserMsgDTO> msgs;
    }
}
