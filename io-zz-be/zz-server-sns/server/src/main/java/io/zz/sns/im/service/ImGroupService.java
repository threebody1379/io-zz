package io.zz.sns.im.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.entity.GroupMember;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 内部 IM 群聊：成员上限 10，入群走 version CAS + 二次计数防超员。
 */
public interface ImGroupService {

    List<GroupDTO> list(ListReq req);

    GroupDTO detail(Long id);

    GroupDTO upsert(UpsertReq req);

    void addMembers(AddMembersReq req);

    List<GroupMemberDTO> listMembers(Long groupId);

    boolean isMember(Long groupId, Long accountId);

    /** 群主开关全员禁言 */
    void setMuted(SetMutedReq req);

    /** 群主移除成员（软删为 QUIT） */
    void removeMembers(RemoveMembersReq req);

    /** 群主按档位设置成员禁言，NONE 表示解除 */
    void muteMember(MuteMemberReq req);

    /** 普通成员主动退群（软删为 QUIT），群主不可退群 */
    void quit(QuitReq req);

    /** 发送消息前的群状态校验：成员身份、全员禁言、个人禁言 */
    void checkSendable(Long groupId, Long accountId);

    /** 成员禁言档位 */
    enum MuteDuration {
        NONE(0),
        TEN_MINUTES(10),
        ONE_HOUR(60),
        ONE_DAY(1440),
        PERMANENT(-1),
        ;
        private final int minutes;

        MuteDuration(int minutes) {
            this.minutes = minutes;
        }

        public int getMinutes() {
            return minutes;
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(ignore = true)
        @Builder.Default
        Integer limitSize = 200;

        public QueryWrapper<Group> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Group.class);
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Group group;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AddMembersReq {
        Long groupId;
        Set<Long> accountIds;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SetMutedReq {
        Long groupId;
        Boolean muted;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RemoveMembersReq {
        Long groupId;
        Set<Long> accountIds;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class MuteMemberReq {
        Long groupId;
        Long accountId;
        MuteDuration duration;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class QuitReq {
        Long groupId;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class GroupDTO extends Group {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class GroupMemberDTO extends GroupMember {
    }
}
