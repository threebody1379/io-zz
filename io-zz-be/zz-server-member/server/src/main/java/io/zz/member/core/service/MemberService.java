package io.zz.member.core.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.member.core.entity.Member;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.iam.account.AccountApi;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;


/**
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface MemberService {

    IPage<MemberDTO> page(PageReq pageReq);

    List<MemberDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        // 昵称模糊匹配
        @CriteriaField(field = "nickname", operator = Operator.LIKE)
        String nicknameLike;
        // 手机号等值（加密列，确定性加密可检索）
        String phone;
        // 关联用户账号ID等值
        Long userId;
        // 注册来源等值
        Member.Source source;
        // 状态等值
        String status;
        // 会员分类ID等值（精确匹配，不含下级分类）
        Long categoryId;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Member, Long>> orderByAsc;
        /**
         * 是否回填关联用户信息：为 true 时按 userId 集合调用 iam 批量查询并写入
         * {@link MemberDTO#getUser()}；仅返回用，不参与数据库条件。
         */
        @CriteriaField(ignore = true)
        Boolean needUser;

        public QueryWrapper<Member> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Member.class);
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
        Member member;
        /**
         * 新增会员时是否同时在 iam 侧创建系统登录用户（用户名取手机号），
         * 创建成功后回写 {@code member.userId}；编辑场景忽略
         */
        Boolean createUser;
        /**
         * 创建系统登录用户时必填：账号所属的 iam 应用ID（由前端手动选择）
         */
        Long appId;
        String scene;
        /** 需要显式置空的实体属性名（如清空会员分类传 categoryId） */
        List<String> updateNullFields;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        MemberDTO member;
        /**
         * 新建系统登录用户时 iam 生成的初始密码（仅该次返回，用于提示管理员转交会员）
         */
        String rawPassword;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberDTO extends Member {
        /**
         * 关联的系统登录用户（iam 侧）：仅在 {@link ListReq#getNeedUser()} 为 true 时回填，
         * 未关联或未开启时为 null；对外的会员数据不直接暴露 userId，统一展示该用户信息。
         */
        private AccountApi.AccountVO user;
    }
}
