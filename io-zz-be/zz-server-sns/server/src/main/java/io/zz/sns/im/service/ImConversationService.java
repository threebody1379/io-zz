package io.zz.sns.im.service;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 内部 IM 会话：单聊双方归一化；群聊指向群主档。
 */
public interface ImConversationService {

    List<ConversationDTO> list(ListReq req);

    /** 审计列表：查询当前租户全部会话，不按当前账号过滤已退群会话与未读数 */
    List<ConversationDTO> auditList(ListReq req);

    ConversationDTO detail(Long id);

    /** 确保当前账号与对端的单聊会话存在（对端账号归属由 AccountApi 在调用方校验） */
    ConversationDTO ensurePrivate(Long peerAccountId, WebOperator operator);

    /** 当前租户可选账号（用于发起单聊下拉框） */
    List<AccountOptionDTO> listAccountOptions(String keyword);

    /** 聊天中查看对方账号资料（仅同租户，含在线状态） */
    AccountProfileDTO profile(Long accountId, WebOperator operator);

    /** 当前租户在线账号 ID 集合 */
    Set<Long> onlineAccountIds(Long tenantId);

    /** 确保群聊会话存在（调用方已校验当前账号是群成员） */
    ConversationDTO ensureGroup(Long groupId, WebOperator operator);

    /** 用最新消息推进会话快照 */
    void touch(Long conversationId, Long messageId, LocalDateTime sendTime, WebOperator operator);

    /** 推进当前账号在该会话的已读水位；未读数由消息 id 与水位比较得出 */
    void markRead(Long conversationId, Long messageId, WebOperator operator);

    /** 撤销已读：回退到上一次推进前的水位，单聊 / 群聊共用同一条水位记录 */
    void markUnread(Long conversationId, WebOperator operator);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        Long groupId;
        @CriteriaField(ignore = true)
        @Builder.Default
        Integer limitSize = 200;

        /** 仅用于装配当前账号未读数，不写请求体 */
        @CriteriaField(ignore = true)
        WebOperator operator;

        public QueryWrapper<Conversation> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Conversation.class);
        }
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ConversationDTO extends Conversation {

        /** 当前账号在该会话的未读数（已套用删除水位与撤回过滤） */
        @TableField(exist = false)
        private Integer unreadCount;

        /** 以下为当前账号的会话设置，双方互不影响 */
        @TableField(exist = false)
        private Boolean muted;
        @TableField(exist = false)
        private Boolean pinned;
        @TableField(exist = false)
        private Boolean blocked;
        @TableField(exist = false)
        private String remark;
        /** 以下为群聊上下文，单聊会话为空 */
        @TableField(exist = false)
        private Long groupOwnerId;
        @TableField(exist = false)
        private Boolean groupMuted;
        /** 当前账号在群内的禁言到期时间 */
        @TableField(exist = false)
        private LocalDateTime memberMuteUntil;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AccountOptionDTO {
        Long id;
        String accountName;
        String nickName;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AccountProfileDTO {
        Long id;
        String accountName;
        String nickName;
        String avatar;
        EnableEnum status;
        Long orgId;
        /** 是否有在线 WebSocket 会话 */
        Boolean online;
    }
}
