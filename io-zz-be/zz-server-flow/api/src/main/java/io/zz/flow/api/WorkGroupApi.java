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
 * 工作组（用户组）跨服务契约：供 ticket-server 等调用方按组ID取成员人员ID。
 * <p>
 * 路径与 flow-server {@code WorkGroupController} 对齐：{@code lb://flow-server/work-group} + {@code /member-person-ids} / {@code /members}。
 * 只暴露调用方关心的人员ID集合，不泄漏 flow 内部实体与表结构。
 * 组不存在 / 已禁用 / 无成员时返回空集合，调用方必须自行拒绝后续操作（不可降级放行）。
 */
@HttpExchange("lb://flow-server/work-group")
public interface WorkGroupApi {

    /**
     * 按工作组ID批量取启用状态的成员人员ID（去重）
     */
    @PostExchange("/member-person-ids")
    List<Long> memberPersonIds(@RequestBody MemberPersonIdsReq req);

    /**
     * 按工作组ID批量取启用状态的成员（去重，含姓名快照），供自动分派回填处理人。
     */
    @PostExchange("/members")
    List<MemberDTO> members(@RequestBody MemberPersonIdsReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class MemberPersonIdsReq {
        private Set<Long> groupIds;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class MemberDTO {
        private Long groupId;
        private Long personId;
        private String personName;
    }
}
