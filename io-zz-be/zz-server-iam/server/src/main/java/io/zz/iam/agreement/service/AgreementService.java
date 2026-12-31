package io.zz.iam.agreement.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.enums.AppEnvEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.iam.agreement.entity.Agreement;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 用户协议Service
 */
public interface AgreementService {

    IPage<AgreementDTO> page(PageReq pageReq);

    List<AgreementDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 面向账户查询当前生效协议（每类协议只返回最新版本）。
     * 允许匿名访问，匿名时只返回不要求登录的协议。
     */
    List<AgreementDTO> published(PublishedReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String code;
        String name;
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        String version;
        EnableEnum status;

        /**
         * 需要全部命中的特性位（AND 语义）
         */
        @CriteriaField(ignore = true)
        Set<Agreement.Feature> enableFeatures;
        /**
         * 需要全部未命中的特性位，用于「只看允许匿名访问的协议」等反向过滤
         */
        @CriteriaField(ignore = true)
        Set<Agreement.Feature> excludeFeatures;
        /**
         * 按适用应用过滤：命中 appIds，或未指定应用（null / 空数组，即全部应用）的协议
         */
        @CriteriaField(ignore = true)
        Long appId;
        /**
         * 按场景过滤：命中该场景，或未指定场景（null，即全场景通用）的协议
         */
        @CriteriaField(ignore = true)
        Agreement.Scene scene;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Agreement, ?>> orderByAsc;

        public QueryWrapper<Agreement> toQueryWrapper() {
            QueryWrapper<Agreement> wrapper = QueryWrapperHelper.fromBean(this, Agreement.class);
            AppEnvEnum env = Optional.ofNullable(AppRuntime.getInstance())
                    .map(AppRuntime::getEnv)
                    .orElse(AppEnvEnum.unknown);
            // 特性位是 bit 位存储，等值查询无法满足，用 BitMask 构造按位条件（单测环境自动切 H2 函数）
            if (!CollectionUtils.isEmpty(enableFeatures)) {
                wrapper.apply(BitMask.buildConditionSqlAllMatch(env, "feature", true,
                        enableFeatures.toArray(new BitMask[0])));
            }
            if (!CollectionUtils.isEmpty(excludeFeatures)) {
                wrapper.apply(BitMask.buildConditionSqlAllMatch(env, "feature", false,
                        excludeFeatures.toArray(new BitMask[0])));
            }
            if (appId != null) {
                wrapper.and(w -> w.isNull("app_ids")
                        .or()
                        .apply("JSON_LENGTH(app_ids) = 0 OR JSON_CONTAINS(app_ids, {0})", String.valueOf(appId)));
            }
            if (scene != null) {
                wrapper.and(w -> w.eq("scene", scene.name()).or().isNull("scene"));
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
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Agreement agreement;
        /**
         * 需要开启的特性（基于库中旧值叠加）
         */
        Set<Agreement.Feature> enableFeatures;
        /**
         * 需要关闭的特性（基于库中旧值移除）
         */
        Set<Agreement.Feature> disableFeatures;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AgreementDTO agreement;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PublishedReq {
        /**
         * 应用编码：按应用过滤协议；匿名访问时必填，还需用它解析租户（与登录 / 注册接口一致）
         */
        String appCode;
        /**
         * 可选：只看某一类协议
         */
        String code;
        /**
         * 可选：按场景返回对应协议，未指定场景的通用协议也会返回
         */
        Agreement.Scene scene;
        /**
         * 由框架从登录上下文注入，不允许前端在请求体里伪造
         */
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AgreementDTO extends Agreement {
        /**
         * 已启用的特性集合，供前端渲染开关
         */
        public Set<Agreement.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(Agreement.Feature.values(), getFeature());
        }
    }
}
