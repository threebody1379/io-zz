package io.zz.flow.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Set;

/**
 * 工作组（用户组）跨服务契约：供 ticket-server 等调用方按组ID取成员用户ID。
 * <p>
 * 路径与 flow-server {@code WorkGroupController} 对齐：{@code lb://flow-server/work-group} + {@code /member-user-ids} / {@code /members}。
 * 只暴露调用方关心的用户ID集合，不泄漏 flow 内部实体与表结构。
 * 组不存在 / 已禁用 / 无成员时返回空集合，调用方必须自行拒绝后续操作（不可降级放行）。
 */
@HttpExchange("lb://flow-server/work-group")
public interface WorkGroupApi {

    /**
     * 按工作组ID批量取启用状态的成员用户ID（去重）
     */
    @PostExchange("/member-user-ids")
    List<Long> memberUserIds(@RequestBody MemberUserIdsReq req);

    /**
     * 按工作组ID批量取启用状态的成员（去重，含姓名快照），供自动分派回填处理人。
     */
    @PostExchange("/members")
    List<MemberDTO> members(@RequestBody MemberUserIdsReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class MemberUserIdsReq {
        private Set<Long> groupIds;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class MemberDTO {
        private Long groupId;
        private Long userId;
        private String userName;
    }
}
