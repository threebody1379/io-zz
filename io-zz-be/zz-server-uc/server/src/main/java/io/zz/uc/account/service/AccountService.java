package io.zz.uc.account.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.person.PersonApi;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.uc.account.RefType;
import io.zz.uc.permission.entity.Role;
import io.zz.uc.account.entity.Account;
import io.zz.uc.account.entity.AccountProfile;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 账户Service：账号本身只存凭据，人员基本信息 / 部门 / 岗位由主数据装配。
 */
public interface AccountService {

    IPage<AccountDTO> page(PageReq pageReq);

    List<AccountDTO> list(ListReq listReq);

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
        String accountName;
        /** 邮箱登录标识（账号字段，加密等值查询） */
        String email;
        /** 手机号登录标识（账号字段，加密等值查询） */
        String phone;
        Long appId;
        /** 关联对象类型（账号字段） */
        RefType refType;
        /** 关联对象ID（账号字段） */
        Long refId;
        EnableEnum status;

        /**
         * 以下条件不在 uc_account 表中，refType = MDM_PERSON 时先经 PersonApi 查出人员ID再收敛账号；
         * 保持前端原有查询参数语义（姓名搜索 / 性别 / 部门 / 关键字）。
         */
        @CriteriaField(ignore = true)
        String nickName;
        @CriteriaField(ignore = true)
        GenderEnum gender;
        @CriteriaField(ignore = true)
        Long orgId;
        @CriteriaField(ignore = true)
        String keyNo;
        @CriteriaField(ignore = true)
        Set<Long> refIds;

        /**
         * 是否返回明文敏感字段（@EncryptField）。detail / upsert / 内部调用设 true，list / page 默认打码
         */
        @CriteriaField(ignore = true)
        Boolean needPlain;

        /**
         * 兼容旧调用方：人员 / 部门 / 岗位信息现在始终装配，以下开关保留但不再生效。
         */
        @CriteriaField(ignore = true)
        Boolean needOrg;
        @CriteriaField(ignore = true)
        Boolean needRoles;
        @CriteriaField(ignore = true)
        Boolean needPosts;

        @CriteriaField(ignore = true)
        Boolean needProfiles;
        @CriteriaField(ignore = true)
        Set<AccountProfile.ProfileType> profileTypes;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Account, ?>> orderByAsc;

        public QueryWrapper<Account> toQueryWrapper() {
            QueryWrapper<Account> query = QueryWrapperHelper.fromBean(this, Account.class);
            if (refIds != null) {
                query.lambda().in(Account::getRefId,
                        refIds.isEmpty() ? Collections.singletonList(-1L) : refIds);
            }
            // 关键字 = 账号名模糊 或 命中主数据人员的关键字搜索结果
            if (StringUtils.isNotBlank(keyNo)) {
                query.lambda().and(w -> w.like(Account::getAccountName, keyNo)
                        .or()
                        .in(Account::getRefId, refIds == null || refIds.isEmpty()
                                ? Collections.singletonList(-1L) : refIds));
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
        Account account;
        /**
         * 角色ID集合, 全量替换
         */
        List<Long> roleIds;
        /**
         * 账号资料，按需更新：已存在类型仅更新传入字段，未存在类型则插入，未传类型不受影响
         */
        Map<AccountProfile.ProfileType, AccountProfile> profiles;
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
        AccountDTO account;
        String rawPassword;
    }

    /**
     * 账号 + 主数据人员信息的组合视图：人员字段为只读装配值，不落 uc_account。
     */
    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AccountDTO extends Account {
        /** 主数据人员ID对应的姓名 */
        String nickName;
        GenderEnum gender;
        /** 主数据人员的首个组织ID（用于登录令牌 / 数据范围） */
        Long orgId;
        /** 主数据人员完整信息 */
        PersonApi.PersonVO person;
        /** 主数据组织的首个组织（兼容既有 org 读取方） */
        io.zz.mdm.org.MdmOrgApi.OrgVO org;
        /** 主数据岗位列表 */
        List<PersonApi.PostVO> posts;
        /** 角色列表 */
        List<Role> roles;
        /** 账号资料 */
        Map<AccountProfile.ProfileType, AccountProfile> profiles;
    }
}
