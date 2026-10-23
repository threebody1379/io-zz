package io.zz.uc.user;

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
 * 用户查询契约
 * <p>
 * 供 flow-server 解析审批人时按用户ID查询用户（如取 {@code orgId} 以定位部门）。
 * 仅声明调用方关心的字段，/user/list 返回的其它字段在反序列化时忽略。
 */
@HttpExchange("lb://uc-server/user")
public interface UserApi {

    /**
     * 按 ID 批量查询用户
     */
    @PostExchange("/list")
    List<UserVO> list(@RequestBody ListByIdsReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListByIdsReq {
        /**
         * 用户ID集合
         */
        private Set<Long> ids;
    }

    @Data
    class UserVO {
        /**
         * 用户ID
         */
        private Long id;
        /**
         * 所属部门ID
         */
        private Long orgId;
    }
}
