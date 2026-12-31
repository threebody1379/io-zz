package io.zz.agent.agent.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.agent.message.AgentMessage;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户会话消息：对话过程中旁路落库的消息流水，按 sessionId 恢复聊天记录。
 * <p>
 * 消息归属（agentId / accountId / threadId）由 {@link AgentUserSessionService} 的会话承载，
 * 这里只存 sessionId；按智能体 / 账号 / thread 查消息时先取 sessionIds 再按 {@code sessionIds} 过滤。
 */
public interface AgentUserMsgService {

    IPage<AgentUserMsgDTO> page(PageReq pageReq);

    List<AgentUserMsgDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 旁路批量追加会话消息（供对话流使用）。
     * <p>
     * 只需填与 {@link AgentMessage} 对齐的字段：{@code sessionId / role / threadId / agentCode /
     * agentType / outputKey / finalOutputKey / msgs}。归属信息（agentId / accountId）由 sessionId 反查回填，
     * {@code msgs} 里多模态分片的 type 按 mimeType 推导、丢弃无引用的脏分片，msgs 为空的消息自动跳过。
     * <p>
     * 不参与模型上下文，仅用于恢复聊天记录；<b>实现内已兜底，失败只告警、不抛异常</b>。
     */
    void append(AppendReq appendReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AppendReq {
        /**
         * 待追加的消息，必须属于同一会话，顺序即落库顺序
         */
        List<AgentUserMsg> msgs;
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

        Long sessionId;

        @CriteriaField(field = "session_id", operator = Operator.IN)
        Set<Long> sessionIds;

        /**
         * 消息角色（= AgentMessage.role）：user / assistant / tool / system
         */
        String role;

        /**
         * 按产出节点输出键过滤
         */
        String outputKey;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<AgentUserMsg, ?>> orderByAsc;

        public QueryWrapper<AgentUserMsg> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, AgentUserMsg.class);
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

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        AgentUserMsg msg;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AgentUserMsgDTO msg;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AgentUserMsgDTO extends AgentUserMsg {

        public Set<AgentUserMsg.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(AgentUserMsg.Feature.values(), getFeature());
        }
    }
}
