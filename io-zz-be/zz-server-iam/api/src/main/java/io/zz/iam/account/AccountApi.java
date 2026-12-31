package io.zz.iam.account;

import io.zz.support.common.enums.DomainType;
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
 * 账号契约
 * <p>
 * 供其它服务按账号ID查询账户（如 flow-server 解析审批人时取 {@code orgId} 以定位部门），
 * 以及按业务数据创建登录账户（如 ecs-server 新增会员时同步开通系统账号）。
 * 仅声明调用方关心的字段，其余字段在序列化/反序列化时忽略。
 */
@HttpExchange("lb://iam-server/account")
public interface AccountApi {

    /**
     * 按 ID 批量查询账户
     */
    @PostExchange("/list")
    List<AccountVO> list(@RequestBody ListByIdsReq req);

    /**
     * 新增/更新账户（内部服务调用）
     * <p>
     * 不带 id 为新增：密码为空时由 iam 侧生成随机密码，并通过 {@link UpsertResp#getRawPassword()} 一次性返回明文；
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
         * 账号ID集合
         */
        private Set<Long> ids;
    }

    @Data
    class AccountVO {
        /**
         * 账号ID
         */
        private Long id;
        /**
         * 账户名
         */
        private String accountName;
        /**
         * 关联对象类型
         */
        private DomainType domainType;
        /**
         * 关联对象ID
         */
        private Long domainId;
        /**
         * 姓名（来自人员主数据）
         */
        private String nickName;
        /**
         * 头像地址（账号资料）
         */
        private String avatar;
        /**
         * 账号状态：ENABLE / DISABLE
         */
        private EnableEnum status;
        /**
         * 所属部门ID（来自人员主数据）
         */
        private Long orgId;
    }

    /**
     * 新增/更新账户入参
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /**
         * 账号ID，为空表示新增
         */
        private Long id;
        /**
         * 账户名，新增必填
         */
        private String accountName;
        /**
         * 密码，新增时为空则由 iam 生成随机密码
         */
        private String password;
        /**
         * 账号所属领域类型；为空默认 EMPLOYEE
         */
        private DomainType domainType;
        /**
         * 领域对象ID；domainType = EMPLOYEE 时为 md_person.id
         */
        private Long domainId;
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
     * 新增/更新账户出参（对齐 iam 侧 {@code AccountService.UpsertDTO}：{@code { account, rawPassword }}）
     */
    @Data
    class UpsertResp {
        /**
         * 账户信息
         */
        private AccountVO account;
        /**
         * 初始密码明文，仅在新建账户或重置密码时返回一次
         */
        private String rawPassword;
    }
}
