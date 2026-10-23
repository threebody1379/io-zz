package io.zz.uc.org;

import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.utils.TreeUtils;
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
 * 组织部门查询契约
 * <p>
 * 供 flow-server 等调用方查询部门树 / 部门主管：
 * <ul>
 *     <li>{@link #tree}：按 rootId + 方向取祖先链或子树，{@code needLeader=true} 时回填部门主管；</li>
 *     <li>{@link #list}：按 ID 批量查询部门（如审批人规则「指定部门主管」取 {@code leader_id}）。</li>
 * </ul>
 * 仅声明调用方关心的字段，服务端返回的其它字段在反序列化时忽略。
 */
@HttpExchange("lb://uc-server/org")
public interface OrgApi {

    /**
     * 按 ID 批量查询部门
     */
    @PostExchange("/list")
    List<OrgVO> list(@RequestBody ListByIdsReq req);

    /**
     * 部门树：按 rootId + 方向取祖先链或子树
     */
    @PostExchange("/tree")
    List<OrgVO> tree(@RequestBody TreeReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListByIdsReq {
        /**
         * 部门ID集合
         */
        private Set<Long> ids;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TreeReq {
        /**
         * 子树根部门ID
         */
        private Long rootId;
        /**
         * 查询方向：DESCENDANTS=子孙，ASCENDANT=祖先（不为空时 rootId 必填）
         */
        private TreeDirectionEnum direction;
        /**
         * 是否回填部门主管
         */
        private Boolean needLeader;
    }

    @Data
    class OrgVO implements TreeUtils.TreeNode<OrgVO, Long> {
        /**
         * 部门ID
         */
        private Long id;
        /**
         * 上级部门ID
         */
        private Long parentId;
        /**
         * 部门主管用户ID
         */
        private Long leaderId;
        /**
         * 子部门（/org/tree 返回）
         */
        private List<OrgVO> children;
        /**
         * 部门主管（needLeader=true 时返回）
         */
        private UserVO leader;
    }

    @Data
    class UserVO {
        /**
         * 用户ID
         */
        private Long id;
        /**
         * 登录名
         */
        private String username;
        /**
         * 昵称
         */
        private String nickName;
    }
}
