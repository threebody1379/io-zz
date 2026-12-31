package io.zz.iam.account.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.enums.OsEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.iam.sso.login.LoginType;
import io.zz.iam.account.entity.AccountSession;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 账号会话Service（登录/刷新产生的会话记录，管理端可查询与强制退出）
 */
public interface AccountSessionService {

    IPage<AccountSessionDTO> page(PageReq pageReq);

    List<AccountSessionDTO> list(ListReq listReq);

    List<Map<String, Object>> stat(StatReq req);

    /**
     * 更新会话（管理端仅支持强制退出：LOGGED_IN -> LOGGED_OUT，不允许人工新增）
     */
    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        /**
         * 所属应用ID（精确）
         */
        Long appId;
        /**
         * 应用名称（精确）
         */
        String appName;
        /**
         * 应用名称（模糊）
         */
        @CriteriaField(field = "appName", operator = Operator.LIKE)
        String appNameLike;
        /**
         * 账号ID（精确）
         */
        Long accountId;
        /**
         * 账户名（精确）
         */
        String accountName;
        /**
         * 账户名（模糊）
         */
        @CriteriaField(field = "account_name", operator = Operator.LIKE)
        String accountNameLike;
        /**
         * 会话状态：LOGGED_IN / LOGGED_OUT
         */
        AccountSession.Status status;
        /**
         * 登录方式
         */
        LoginType loginType;
        /**
         * 登录平台
         */
        OsEnum loginOs;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<AccountSession, ?>> orderByAsc;

        public QueryWrapper<AccountSession> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, AccountSession.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        AccountSession accountSession;

        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AccountSessionDTO session;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AccountSessionDTO extends AccountSession {
    }
}
