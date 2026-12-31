package io.zz.iam.agreement.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.iam.IamResultCode;
import io.zz.iam.agreement.dao.AgreementMapper;
import io.zz.iam.agreement.entity.Agreement;
import io.zz.iam.agreement.service.AgreementBeanConverter;
import io.zz.iam.agreement.service.AgreementService;
import io.zz.iam.app.service.AppService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgreementServiceImpl extends ServiceImpl<AgreementMapper, Agreement> implements AgreementService {

    private final AgreementBeanConverter beanConverter;
    private final AppService appService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Agreement agreement = req.getAgreement();
        Zssert.checkNonNull(agreement, "协议不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(agreement.getCode(), "协议编码不能为空");
        Zssert.checkStringNotEmpty(agreement.getName(), "协议名称不能为空");
        Zssert.checkStringNotEmpty(agreement.getContent(), "协议内容不能为空");
        Zssert.checkStringNotEmpty(agreement.getVersion(), "协议版本不能为空");

        if (agreement.getStatus() == null) {
            agreement.setStatus(EnableEnum.ENABLE);
        }

        // 编码 + 版本必须唯一，否则签署记录里的版本快照会指向有歧义的文本
        Zssert.check(count(Wrappers.<Agreement>lambdaQuery()
                        .eq(Agreement::getCode, agreement.getCode())
                        .eq(Agreement::getVersion, agreement.getVersion())
                        .ne(agreement.getId() != null, Agreement::getId, agreement.getId())) == 0,
                ResultCode.INVALID_PARAMS, "协议[{}/{}]已存在", agreement.getCode(), agreement.getVersion());

        AgreementDTO exist = Optional.ofNullable(agreement.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        // 特性位：开启/关闭（未传则保持不变），必须基于库中旧值叠加
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Agreement::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature,
                    Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature,
                    Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            agreement.setFeature(feature);
        }

        if (agreement.getId() == null) {
            agreement.setCreator(req.getOperator().getOperatorName());
            agreement.setCreatorId(req.getOperator().getOperatorId());
            agreement.setModifier(req.getOperator().getOperatorName());
            agreement.setModifierId(req.getOperator().getOperatorId());
            save(agreement);
        } else {
            Zssert.checkNonNull(exist, IamResultCode.AGREEMENT_NOT_FOUND);
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(agreement, "id");
            agreement.setModifier(req.getOperator().getOperatorName());
            agreement.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(agreement);
            }
        }

        AgreementDTO upserted = list(ListReq.builder().id(agreement.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .agreement(upserted)
                .build();
    }

    @Override
    public List<AgreementDTO> published(PublishedReq req) {
        Zssert.checkNonNull(req, "查询参数不能为空");
        WebOperator operator = req.getOperator();
        boolean loggedIn = operator != null && operator.getOperatorId() != null;
        // 应用编码既用于筛选适用应用，也用于匿名请求解析租户
        Long appId = null;
        if (StringUtils.isNotBlank(req.getAppCode())) {
            AppService.AppDTO app = appService.getByCode(req.getAppCode());
            Zssert.checkNonNull(app, IamResultCode.APP_NOT_FOUND);
            appId = app.getId();
            if (!loggedIn) {
                // 匿名请求没有登录上下文，DataIsolationContext 为空会查到 SYS_TENANT
                DataIsolationContext.init(app.getTenantId());
            }
        } else {
            Zssert.check(loggedIn, ResultCode.INVALID_PARAMS, "匿名访问时应用编码不能为空");
        }

        List<AgreementDTO> agreements = list(ListReq.builder()
                .code(req.getCode())
                .status(EnableEnum.ENABLE)
                .appId(appId)
                .scene(req.getScene())
                // 匿名只暴露未开启 REQUIRE_LOGIN 的协议；已登录则不过滤该项
                .excludeFeatures(loggedIn ? null : Set.of(Agreement.Feature.REQUIRE_LOGIN))
                .build());
        if (CollectionUtils.isEmpty(agreements)) {
            return List.of();
        }
        // 同一编码只返回最新版本（id 最大），历史版本不推给前端
        Map<String, AgreementDTO> latest = agreements.stream()
                .collect(Collectors.toMap(Agreement::getCode, Function.identity(),
                        (a, b) -> a.getId() >= b.getId() ? a : b, LinkedHashMap::new));
        return List.copyOf(latest.values());
    }

    @Override
    public IPage<AgreementDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Agreement> wrapper = req.toQueryWrapper();
        IPage<Agreement> page = page(PageConverter.toMybatis(req, Agreement.class), wrapper);
        return page.convert(beanConverter::fromAgreement);
    }

    @Override
    public List<AgreementDTO> list(ListReq req) {
        QueryWrapper<Agreement> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromAgreement)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Agreement.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
