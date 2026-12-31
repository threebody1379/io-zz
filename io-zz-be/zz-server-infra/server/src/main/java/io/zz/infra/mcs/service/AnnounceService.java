package io.zz.infra.mcs.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.mcs.entity.Announce;
import io.zz.infra.mcs.entity.AnnounceViewLog;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.BooleanUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 公告：管理端维护 + C 端可见列表与已读上报。
 * <p>
 * 公告不带 orgId，不受 org 数据权限插件的行级过滤影响；可见性由 {@link Announce#getScope()} 与
 * {@link Announce#getScopeIds()} 声明，C 端 {@code onlyMine} 按登录账户过滤（条件内联在
 * {@link ListReq#toQueryWrapper()} 中）。
 * 管理端列表因此是全租户数据，访问入口需由接口权限（角色/菜单）控制。
 * <p>
 * 接口只暴露 page / list / detail / upsert / web-options（详见 AGENTS.md）。状态流转（发布/撤销）
 * 一律收敛到 {@link #upsert(UpsertReq)}，C 端可见与阅读记录分别用 {@code ListReq} 的
 * {@code onlyMine} / {@code needViewLogs} 表达。已读上报（/view）逻辑在 Controller 层。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface AnnounceService {

    IPage<AnnounceDTO> page(PageReq pageReq);

    List<AnnounceDTO> list(ListReq listReq);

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
        String bizType;
        @CriteriaField(field = "title", operator = Operator.LIKE)
        String titleLike;
        Announce.Status status;
        Announce.Scope scope;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Boolean needViewCount;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Announce, Long>> orderByAsc;

        // ---- C 端可见列表 ----
        /**
         * 仅我可见：已发布且在有效期内、命中可见范围（scope + scopeIds 命中当前账户/部门）。
         * 为 true 时忽略 status/scope 等值过滤，改由 toQueryWrapper 构建可见性条件。
         */
        @CriteriaField(ignore = true)
        Boolean onlyMine;
        /**
         * 仅我可见模式下，排除已读公告
         */
        @CriteriaField(ignore = true)
        Boolean onlyUnviewed;
        /**
         * 返回每条公告的阅读记录（管理端查看谁读了，不分页）
         */
        @CriteriaField(ignore = true)
        Boolean needViewLogs;
        /**
         * 当前登录用户，仅 onlyMine 模式需要（用于可见范围与已读判定）
         */
        @CriteriaField(ignore = true)
        WebOperator operator;

        public QueryWrapper<Announce> toQueryWrapper() {
            QueryWrapper<Announce> wrapper = QueryWrapperHelper.fromBean(this, Announce.class);
            if (BooleanUtils.isTrue(onlyMine)) {
                WebOperator op = this.operator;
                Zssert.checkNonNull(op, "操作人不能为空");
                Long accountId = op.getOperatorId();
                Zssert.checkNonNull(accountId, "未登录用户无法获取公告");
                Long orgId = op.getOperatorOrgId();
                LocalDateTime now = LocalDateTime.now();
                wrapper.eq("status", Announce.Status.PUBLISHED.name())
                        .and(x -> x.isNull("expire_time").or().gt("expire_time", now))
                        .and(x -> {
                            x.eq("scope", Announce.Scope.ALL.name());
                            if (orgId != null) {
                                x.or(o -> o.eq("scope", Announce.Scope.ORG.name())
                                        .apply("JSON_CONTAINS(scope_ids, {0})", String.valueOf(orgId)));
                            }
                            x.or(o -> o.eq("scope", Announce.Scope.ACCOUNT.name())
                                    .apply("JSON_CONTAINS(scope_ids, {0})", String.valueOf(accountId)));
                        })
                        .orderByAsc("priority")
                        .orderByDesc("id");
                if (BooleanUtils.isTrue(onlyUnviewed)) {
                    wrapper.notExists("select 1 from announce_view_log l "
                            + "where l.announce_id = announce.id and l.account_id = {0}", accountId);
                }
            }
            return wrapper;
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
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Announce announce;

        Set<Announce.Feature> enableFeatures;
        Set<Announce.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AnnounceDTO announce;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AnnounceDTO extends Announce {
        /**
         * 当前用户是否已读：仅 onlyMine 列表组装
         */
        private Boolean viewed;

        /**
         * 阅读人数：仅 needViewCount = true 时组装
         */
        private Long viewCount;

        /**
         * 阅读记录：仅 needViewLogs = true 时组装（管理端查看谁读了）
         */
        private List<AnnounceViewLog> viewLogs;

        public Set<Announce.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(Announce.Feature.values(), getFeature());
        }
    }
}
