package io.zz.sns.external.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.Fan;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 粉丝档案标准 CRUD：page / list / upsert。
 * <p>
 * 平台拉取与批量同步不放在本服务，统一由 {@code FanSyncSupport} 编排；
 * 事件入口的单条变更也走 upsert，保证写库与事件只有一条路径。
 */
public interface FanService {

    IPage<FanDTO> page(PageReq pageReq);

    List<FanDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /** 批量新增 / 更新：insert 与 update 分两批提交 */
    BatchUpsertDTO upsertBatch(BatchUpsertReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Fan fan;
        /** 需要显式置空的实体属性名，仅 followTime / ext 可空 */
        List<String> updateNullFields;
        /** 由 Controller / Support 从登录上下文注入 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        FanDTO fan;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class BatchUpsertReq {
        List<Fan> fans;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class BatchUpsertDTO {
        Integer inserted;
        Integer updated;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 按账号收口 */
        Long accountId;

        Account.Platform platform;
        String platformFanId;

        @CriteriaField(field = "platformFanId", operator = Operator.IN)
        Set<String> platformFanIds;

        String unionId;
        Fan.FollowStatus status;

        @CriteriaField(field = "nickname", operator = Operator.LIKE)
        String nicknameLike;

        @CriteriaField(ignore = true)
        Integer limitSize;

        public QueryWrapper<Fan> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Fan.class);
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
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class FanDTO extends Fan {
    }
}
