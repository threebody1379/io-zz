package io.zz.iam.permission;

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
 * 角色查询契约
 * <p>
 * 供 flow-server 解析审批人规则「系统角色」：按角色ID查角色，{@code needAccounts=true} 时返回角色下的账户。
 * 仅声明调用方关心的字段，/role/list 返回的其它字段在反序列化时忽略。
 */
@HttpExchange("lb://iam-server/role")
public interface RoleApi {

    /**
     * 按 ID 批量查询角色
     */
    @PostExchange("/list")
    List<RoleVO> list(@RequestBody ListByIdsReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListByIdsReq {
        /**
         * 角色ID集合
         */
        private Set<Long> ids;
        /**
         * 是否回填角色下的账户
         */
        private Boolean needAccounts;
    }

    @Data
    class RoleVO {
        /**
         * 角色ID
         */
        private Long id;
        /**
         * 角色下的账户（needAccounts=true 时返回）
         */
        private List<AccountVO> accounts;
    }

    @Data
    class AccountVO {
        /**
         * 账号ID
         */
        private Long id;
    }
}
