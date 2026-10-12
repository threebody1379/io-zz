package io.zz.infra.shorturl.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.base.Strings;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.infra.shorturl.dao.ShortUrlRuleMapper;
import io.zz.infra.shorturl.entity.ShortUrlRule;
import io.zz.infra.shorturl.service.BeanConverter;
import io.zz.infra.shorturl.service.ShortUrlRuleService;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.redis.coordinate.EntityCoordinate;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ShortUrlRuleServiceImpl extends ServiceImpl<ShortUrlRuleMapper, ShortUrlRule> implements ShortUrlRuleService {

    private final BeanConverter beanConverter;
    private final ObjectProvider<EntityCoordinate> entityCoordinateProvider;
    private final AppRuntime appRuntime;

    /**
     * code -> 规则 缓存：未命中回源 DB，规则不存在抛 ENTITY_NOT_FOUND；超过访问过期时间自动失效。
     */
    private final LoadingCache<String, ShortUrlRule> ruleCodeCache = CacheBuilder.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(10))
            .build(new CacheLoader<>() {
                @Override
                public ShortUrlRule load(String code) {
                    return list(ListReq.builder()
                            .code(code)
                            .limitSize(1)
                            .build()).stream()
                            .findFirst()
                            .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
                }
            });

    @PostConstruct
    public void init() {
        EntityCoordinate entityCoordinate = entityCoordinateProvider.getIfAvailable();
        if (entityCoordinate != null) {
            entityCoordinate.register(new EntityCoordinate.CoordinateListener(
                    e -> e.getServername().equals(appRuntime.getServername())
                            && ShortUrlRule.class.getSimpleName().equals(e.getEntityName()),
                    e -> ruleCodeCache.invalidate(e.getEntityKey())));
        }
    }

    @Override
    public ShortUrlRule getCachedByCode(String code) {
        return ruleCodeCache.getUnchecked(code);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ShortUrlRule rule = req.getShortUrlRule();
        Zssert.checkNonNull(rule, "短链规则不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        boolean isChanged;
        if (rule.getId() == null) {
            rule.setCreator(req.getOperator().getOperatorName());
            rule.setCreatorId(req.getOperator().getOperatorId());
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(rule);
        } else {
            // Code 不可修改：更新请求若带入 code，必须与库中现有值一致（允许不传 code）
            if (!Strings.isNullOrEmpty(rule.getCode())) {
                ShortUrlRule existing = getById(rule.getId());
                Zssert.checkNonNull(existing, "短链规则不存在");
                Zssert.isTrue(rule.getCode().equals(existing.getCode()), "Code不能修改");
            }
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(rule, "id");
            rule.setModifier(req.getOperator().getOperatorName());
            rule.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(rule);
        }

        ShortUrlRuleDTO upserted = list(ListReq.builder().id(rule.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);

        if (isChanged) {
            // 规则变更：广播失效本节点及同服务其它节点的 code 缓存
            Optional.ofNullable(entityCoordinateProvider.getIfAvailable())
                    .ifPresent(e -> e.notify(EntityCoordinate.PublishEntity.builder()
                            .entityName(ShortUrlRule.class.getSimpleName())
                            .entityKey(rule.getCode())
                            .build()));
        }

        return UpsertDTO.builder()
                .shortUrlRule(upserted)
                .build();
    }

    @Override
    public IPage<ShortUrlRuleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ShortUrlRule> wrapper = req.toQueryWrapper();
        IPage<ShortUrlRule> page = page(PageConverter.toMybatis(req, ShortUrlRule.class), wrapper);
        return page.convert(beanConverter::fromShortUrlRule);
    }

    @Override
    public List<ShortUrlRuleDTO> list(ListReq req) {
        QueryWrapper<ShortUrlRule> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        return list(wrapper).stream()
                .map(beanConverter::fromShortUrlRule)
                .collect(Collectors.toList());
    }
}
