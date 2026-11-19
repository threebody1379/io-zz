package io.zz.uc.user;

import io.zz.support.common.enums.EnableEnum;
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
 * 用户契约
 * <p>
 * 供其它服务按用户ID查询用户（如 flow-server 解析审批人时取 {@code orgId} 以定位部门），
 * 以及按业务数据创建登录用户（如 ecs-server 新增会员时同步开通系统账号）。
 * 仅声明调用方关心的字段，其余字段在序列化/反序列化时忽略。
 */
@HttpExchange("lb://uc-server/user")
public interface UserApi {

    /**
     * 按 ID 批量查询用户
     */
    @PostExchange("/list")
    List<UserVO> list(@RequestBody ListByIdsReq req);

    /**
     * 新增/更新用户（内部服务调用）
     * <p>
     * 不带 id 为新增：密码为空时由 uc 侧生成随机密码，并通过 {@link UpsertResp#getRawPassword()} 一次性返回明文；
     * 带 id 为更新：需要重置密码时置 {@code resetPassword=true}。
     */
    @PostExchange("/upsert")
    UpsertResp upsert(@RequestBody UpsertReq req);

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
         * 用户名
         */
        private String username;
        /**
         * 昵称
         */
        private String nickName;
        /**
         * 所属部门ID
         */
        private Long orgId;
    }

    /**
     * 新增/更新用户入参
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /**
         * 用户ID，为空表示新增
         */
        private Long id;
        /**
         * 用户名，新增必填
         */
        private String username;
        /**
         * 密码，新增时为空则由 uc 生成随机密码
         */
        private String password;
        /**
         * 昵称
         */
        private String nickName;
        /**
         * 邮箱
         */
        private String email;
        /**
         * 手机号
         */
        private String phone;
        /**
         * 所属应用ID，与 appCode 二选一（都传时以 appId 为准）
         */
        private Long appId;
        /**
         * 所属应用编码，跨服务调用通常只有编码
         */
        private String appCode;
        /**
         * 所属部门ID，为空时取操作人部门
         */
        private Long orgId;
        /**
         * 岗位编码集合（主数据 md_post.code），全量替换
         */
        private Set<String> postCodes;
        /**
         * 角色ID集合，全量替换
         */
        private Set<Long> roleIds;
        /**
         * 状态，新增时为空则默认启用
         */
        private EnableEnum status;
        /**
         * 是否重置密码（仅更新场景生效）
         */
        private boolean resetPassword;
    }

    /**
     * 新增/更新用户出参（对齐 uc 侧 {@code UserService.UpsertDTO}：{@code { user, rawPassword }}）
     */
    @Data
    class UpsertResp {
        /**
         * 用户信息
         */
        private UserVO user;
        /**
         * 初始密码明文，仅在新建用户或重置密码时返回一次
         */
        private String rawPassword;
    }
}
