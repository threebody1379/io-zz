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
