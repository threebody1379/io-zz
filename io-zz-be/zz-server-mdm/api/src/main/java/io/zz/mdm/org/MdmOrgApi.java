package io.zz.mdm.org;

import io.zz.support.common.enums.EnableEnum;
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
 * 组织主数据对外契约：iam / flow 等服务的组织树、部门主管统一走这里。
 *
 * <p>调用方看到的组织 ID 即 md_org.id，与数据权限 allowOrgIds、各业务表 org_id 使用同一 ID 空间。
 */
@HttpExchange("lb://mdm-server/org")
public interface MdmOrgApi {

    /** 按 ID 批量查询组织 */
    @PostExchange("/list")
    List<OrgVO> list(@RequestBody ListReq req);

    /** 按 rootId 取祖先链或子树 */
    @PostExchange("/tree")
    List<OrgVO> tree(@RequestBody TreeReq req);

    /** 新增/更新组织（内部服务调用需显式传操作人信息） */
    @PostExchange("/upsert")
    UpsertResp upsert(@RequestBody UpsertReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        private Set<Long> ids;
        /** 状态过滤（数据范围 ALL 只取启用组织） */
        private EnableEnum status;
        /** 是否按 leaderId 回填部门主管 */
        private Boolean needLeader;
        private Integer limitSize;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TreeReq {
        private Long rootId;
        private TreeDirectionEnum direction;
        private Boolean needLeader;
        private EnableEnum status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        private Long id;
        private String code;
        private String name;
        private String orgType;
        private Long parentId;
        private Integer priority;
        private Long leaderId;
        private EnableEnum status;
        private Long tenantId;
        private Long creatorId;
        private String creator;
    }

    @Data
    class UpsertResp {
        private OrgVO org;
    }

    @Data
    class OrgVO implements TreeUtils.TreeNode<OrgVO, Long> {
        private Long id;
        private String code;
        private String name;
        private Long parentId;
        private String idPath;
        private String orgType;
        private Long leaderId;
        private EnableEnum status;
        private List<OrgVO> children;
        /** needLeader=true 时返回 */
        private UserVO leader;
    }

    @Data
    class UserVO {
        private Long id;
        private String username;
        private String nickName;
    }
}
