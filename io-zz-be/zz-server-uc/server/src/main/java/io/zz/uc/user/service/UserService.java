package io.zz.uc.user.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.google.common.collect.Sets;
import io.zz.mdm.org.PostApi;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.MysqlJsonHelper;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.uc.org.entity.Org;
import io.zz.uc.permission.entity.Role;
import io.zz.uc.user.entity.User;
import io.zz.uc.user.entity.UserProfile;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户Service
 */
public interface UserService {

    IPage<UserDTO> page(PageReq pageReq);

    List<UserDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String username;
        String nickName;
        /**
         * 搜索关键字：用户名或昵称模糊匹配（人员选择器等搜索场景），
         * 在 {@link #toQueryWrapper()} 中展开为两个条件的 OR。
         */
        @CriteriaField(ignore = true)
        String keyNo;
        GenderEnum gender;
        String email;
        String phone;
        Long appId;
        /** 岗位编码过滤：仅返回 post_codes 含该编码的用户 */
        @CriteriaField(ignore = true)
        String postCodesContains;
        Long orgId;
        EnableEnum status;

        /**
         * 是否返回明文敏感字段（@EncryptField）。detail / upsert / 内部调用设 true，list / page 默认打码
         */
        @CriteriaField(ignore = true)
        Boolean needPlain;

        @CriteriaField(ignore = true)
        Boolean needOrg;
        @CriteriaField(ignore = true)
        Boolean needRoles;
        @CriteriaField(ignore = true)
        Boolean needPosts;

        @CriteriaField(ignore = true)
        Boolean needProfiles;
        @CriteriaField(ignore = true)
        Set<UserProfile.ProfileType> profileTypes;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<User, ?>> orderByAsc;

        public QueryWrapper<User> toQueryWrapper() {
            QueryWrapper<User> query = QueryWrapperHelper.fromBean(this, User.class);
            if (StringUtils.isNotBlank(postCodesContains)) {
                MysqlJsonHelper.buildJsonContains(query, "post_codes", "$", Sets.newHashSet(postCodesContains));
            }
            // 关键字展开为 (username like %keyNo% or nick_name like %keyNo%)，
            // 用 and(...) 包裹，避免 OR 破坏其它等值条件
            if (StringUtils.isNotBlank(keyNo)) {
                query.lambda().and(wrapper -> wrapper
                        .like(User::getUsername, keyNo)
                        .or()
                        .like(User::getNickName, keyNo));
            }
            return query;
        }
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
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
        User user;
        /**
         * 角色ID集合, 全量替换
         */
        List<Long> roleIds;
        /**
         * 用户资料，按需更新：已存在类型仅更新传入字段，未存在类型则插入，未传类型不受影响
         */
        Map<UserProfile.ProfileType, UserProfile> profiles;
        String scene;
        /**
         * 是否重置密码：为 true 时编辑场景将重新生成随机密码并写入
         */
        boolean resetPassword;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        UserDTO user;
        String rawPassword;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class UserDTO extends User {
        /**
         * 角色列表
         */
        List<Role> roles;
        /**
         * 所属部门
         */
        Org org;
        /**
         * 岗位列表（needPosts=true 时按 post_codes 从主数据装配）
         */
        List<PostApi.PostVO> posts;
        /**
         * 用户资料
         */
        Map<UserProfile.ProfileType, UserProfile> profiles;
    }
}
