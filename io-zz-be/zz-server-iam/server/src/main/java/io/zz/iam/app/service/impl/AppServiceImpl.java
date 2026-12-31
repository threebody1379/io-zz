package io.zz.iam.app.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.iam.app.dao.AppItemMapper;
import io.zz.iam.app.dao.AppMapper;
import io.zz.iam.app.entity.App;
import io.zz.iam.app.entity.AppItem;
import io.zz.iam.app.event.inner.AppEventCode;
import io.zz.iam.app.event.inner.payload.AppUpsertedPayload;
import io.zz.iam.app.service.AppBeanConverter;
import io.zz.iam.app.service.AppService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppServiceImpl extends ServiceImpl<AppMapper, App> implements AppService {

    private final EventProducer eventProducer;
    private final AppBeanConverter appBeanConverter;
    private final AppItemMapper appItemMapper;

    private final LoadingCache<String, AppDTO> appCache = CacheBuilder.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(10))
            .maximumSize(10)
            .build(new CacheLoader<String, AppDTO>() {
                @Override
                public AppDTO load(String key) throws Exception {
                    return appBeanConverter.fromApp(baseMapper.getByCode(key));
                }
            });

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        App app = req.getApp();
        Zssert.checkNonNull(app, "应用不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(app.getName(), "应用名称不能为空");
        if (app.getAccessTokenTtl() != null) {
            Zssert.check(app.getAccessTokenTtl() > 0, ResultCode.INVALID_PARAMS, "accessToken有效期必须为正数");
        }
        if (app.getRefreshTokenTtl() != null) {
            Zssert.check(app.getRefreshTokenTtl() > 0, ResultCode.INVALID_PARAMS, "refreshToken有效期必须为正数");
        }

        AppDTO exist = Optional.ofNullable(app.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (app.getId() == null) {
            if (app.getCode() != null) {
                Zssert.check(count(Wrappers.<App>lambdaQuery().eq(App::getCode, app.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "应用编码[{}]已存在", app.getCode());
            }
            app.setCode(IdWorker.getIdStr(App.class));
            // 新建且未传密钥时自动生成
            if (app.getAppSecret() == null) {
                app.setAppSecret(UUIDBuilder.generateLongUuid());
            }
            app.setCreator(req.getOperator().getOperatorName());
            app.setCreatorId(req.getOperator().getOperatorId());
            app.setModifier(req.getOperator().getOperatorName());
            app.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(app);
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(app, "id");
            app.setModifier(req.getOperator().getOperatorName());
            app.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(app);
        }

        // 更新应用发布项：无 id 新增、有 id 更新（同一应用同一平台仅一条配置）
        if (!CollectionUtils.isEmpty(req.getItems())) {
            List<AppItem> inserts = req.getItems().stream().filter(p -> p.getId() == null)
                    .map(e -> e.toBuilder()
                            .appId(app.getId())
                            .creator(req.getOperator().getOperatorName())
                            .creatorId(req.getOperator().getOperatorId())
                            .modifier(req.getOperator().getOperatorName())
                            .modifierId(req.getOperator().getOperatorId())
                            .build())
                    .collect(Collectors.toList());

            for (AppItem insert : inserts) {
                Zssert.checkNonNull(insert.getOs(), "平台(OS)不能为空");
                Zssert.check(appItemMapper.selectCount(Wrappers.<AppItem>lambdaQuery()
                                .eq(AppItem::getAppId, app.getId())
                                .eq(AppItem::getOs, insert.getOs())) == 0,
                        ResultCode.INVALID_PARAMS, "应用[{}]的{}端发布项已存在", app.getId(), insert.getOs());
            }
            if (!CollectionUtils.isEmpty(inserts)) {
                appItemMapper.insert(inserts);
                isChanged = true;
            }

            List<AppItem> updates = req.getItems().stream().filter(p -> p.getId() != null)
                    .map(e -> {
                        Zssert.check(e.getAppId() == null, ResultCode.INVALID_PARAMS, "AppId不能修改");
                        return e.toBuilder()
                                .modifier(req.getOperator().getOperatorName())
                                .modifierId(req.getOperator().getOperatorId())
                                .build();
                    })
                    .collect(Collectors.toList());

            if (!CollectionUtils.isEmpty(updates)) {
                appItemMapper.updateById(updates);
                isChanged = true;
            }
        }

        AppDTO upserted = list(ListReq.builder().id(app.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(AppEventCode.APP_UPSERTED,
                    AppUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .app(upserted)
                .build();
    }

    @Override
    public AppDTO getByCode(String code) {
        return appCache.getUnchecked(code);
    }

    @Override
    public IPage<AppDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<App> wrapper = req.toQueryWrapper();
        IPage<App> page = page(PageConverter.toMybatis(req, App.class), wrapper);

        IPage<AppDTO> res = page.convert(appBeanConverter::fromApp);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<AppDTO> list(ListReq req) {
        QueryWrapper<App> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<AppDTO> res = list(wrapper).stream()
                .map(appBeanConverter::fromApp)
                .collect(Collectors.toList());

        assemble(res, req);
        return res;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(App.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 按需装配应用发布项
     */
    private void assemble(List<AppDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (!BooleanUtils.isTrue(req.getNeedItems())) {
            return;
        }
        Set<Long> appIds = records.stream().map(App::getId).collect(Collectors.toSet());
        Map<Long, List<AppItem>> items = appItemMapper.selectList(Wrappers.<AppItem>lambdaQuery()
                        .in(AppItem::getAppId, appIds)
                        .last("limit 10000")
                        .orderByAsc(AppItem::getId))
                .stream()
                .collect(Collectors.groupingBy(AppItem::getAppId));
        records.forEach(e -> e.setItems(items.get(e.getId())));
    }
}
