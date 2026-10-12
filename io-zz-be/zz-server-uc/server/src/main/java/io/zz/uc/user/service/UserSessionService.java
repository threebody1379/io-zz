package io.zz.uc.user.service;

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
import io.zz.uc.sso.login.LoginType;
import io.zz.uc.user.entity.UserSession;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户会话Service（登录/刷新产生的会话记录，管理端可查询与强制退出）
 */
public interface UserSessionService {

    IPage<UserSessionDTO> page(PageReq pageReq);

    List<UserSessionDTO> list(ListReq listReq);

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
         * 用户ID（精确）
         */
        Long userId;
        /**
         * 用户名（精确）
         */
        String username;
        /**
         * 用户名（模糊）
         */
        @CriteriaField(field = "username", operator = Operator.LIKE)
        String usernameLike;
        /**
         * 会话状态：LOGGED_IN / LOGGED_OUT
         */
        UserSession.Status status;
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
        List<SFunction<UserSession, ?>> orderByAsc;

        public QueryWrapper<UserSession> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, UserSession.class);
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
        UserSession userSession;

        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        UserSessionDTO session;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class UserSessionDTO extends UserSession {
    }
}
