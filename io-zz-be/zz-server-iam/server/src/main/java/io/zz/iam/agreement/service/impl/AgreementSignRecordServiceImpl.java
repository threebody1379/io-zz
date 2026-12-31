package io.zz.iam.agreement.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.iam.IamResultCode;
import io.zz.iam.agreement.dao.AgreementSignRecordMapper;
import io.zz.iam.agreement.entity.Agreement;
import io.zz.iam.agreement.entity.AgreementSignRecord;
import io.zz.iam.agreement.service.AgreementBeanConverter;
import io.zz.iam.agreement.service.AgreementService;
import io.zz.iam.agreement.service.AgreementSignRecordService;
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
public class AgreementSignRecordServiceImpl extends ServiceImpl<AgreementSignRecordMapper, AgreementSignRecord>
        implements AgreementSignRecordService {

    private final AgreementBeanConverter beanConverter;
    private final AgreementService agreementService;
    private final AppService appService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public SignDTO sign(SignReq req) {
        Zssert.checkNonNull(req, "签署参数不能为空");
        Zssert.checkNonNull(req.getAgreementId(), "协议ID不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        WebOperator operator = req.getOperator();
        boolean loggedIn = operator.getOperatorId() != null;
        Long appId = null;
        if (StringUtils.isNotBlank(req.getAppCode())) {
            AppService.AppDTO app = appService.getByCode(req.getAppCode());
            Zssert.checkNonNull(app, IamResultCode.APP_NOT_FOUND);
            appId = app.getId();
            if (!loggedIn) {
                // 匿名请求没有登录上下文，按应用编码解析租户，否则协议查询会被 SYS_TENANT 过滤掉
                DataIsolationContext.init(app.getTenantId());
            }
        } else {
            Zssert.check(loggedIn, ResultCode.INVALID_PARAMS, "匿名签署时应用编码不能为空");
        }

        AgreementService.AgreementDTO agreement = agreementService.list(AgreementService.ListReq.builder()
                        .id(req.getAgreementId())
                        .status(EnableEnum.ENABLE)
                        .appId(appId)
                        .build()).stream().findFirst()
                .orElseThrow(IamResultCode.AGREEMENT_NOT_FOUND::toException);
        Zssert.check(!Agreement.Feature.REQUIRE_LOGIN.isEnabled(agreement.getFeature()) || loggedIn,
                IamResultCode.AGREEMENT_LOGIN_REQUIRED);

        SignRecordDTO signed = findSigned(req, loggedIn, operator);
        if (signed != null) {
            return SignDTO.builder().record(signed).build();
        }

        AgreementSignRecord record = AgreementSignRecord.builder()
                .agreementId(agreement.getId())
                .accountId(loggedIn ? operator.getOperatorId() : null)
                .accountName(loggedIn ? Optional.ofNullable(operator.getOperatorName()).orElse("") : "")
                .signIp(Optional.ofNullable(req.getSignIp()).orElse(""))
                .signOs(Optional.ofNullable(req.getSignOs()).orElse(""))
                .signVersion(Optional.ofNullable(req.getSignVersion()).orElse(""))
                .signFingerprint(Optional.ofNullable(req.getSignFingerprint()).orElse(""))
                // append-only 表的 creator_id 非空，匿名签署用 0 / 匿名用户占位
                .creator(loggedIn ? operator.getOperatorName() : "匿名用户")
                .creatorId(loggedIn ? operator.getOperatorId() : 0L)
                .build();
        save(record);

        SignRecordDTO upserted = list(ListReq.builder().id(record.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return SignDTO.builder().record(upserted).build();
    }

    @Override
    public List<AgreementService.AgreementDTO> pending(PendingReq req) {
        Zssert.checkNonNull(req, "查询参数不能为空");
        Zssert.checkNonNull(req.getAccountId(), "账号ID不能为空");
        // 只检查登录后强制签署的协议：匿名签署记录不归属账户，登录后无法判断是否已签
        List<AgreementService.AgreementDTO> agreements = agreementService.list(AgreementService.ListReq.builder()
                .status(EnableEnum.ENABLE)
                .enableFeatures(Set.of(Agreement.Feature.FORCE_SIGN, Agreement.Feature.REQUIRE_LOGIN))
                .build());
        if (CollectionUtils.isEmpty(agreements)) {
            return List.of();
        }
        Map<String, AgreementService.AgreementDTO> latest = agreements.stream()
                .collect(Collectors.toMap(Agreement::getCode, Function.identity(),
                        (a, b) -> a.getId() >= b.getId() ? a : b, LinkedHashMap::new));
        Set<Long> agreementIds = latest.values().stream()
                .map(Agreement::getId)
                .collect(Collectors.toSet());
        Set<Long> signedIds = list(ListReq.builder()
                        .accountId(req.getAccountId())
                        .agreementIds(agreementIds)
                        .build()).stream()
                .map(AgreementSignRecord::getAgreementId)
                .collect(Collectors.toSet());
        return latest.values().stream()
                .filter(e -> !signedIds.contains(e.getId()))
                .toList();
    }

    /**
     * 幂等：登录账户按 accountId，匿名按设备指纹，避免重复插入 append-only 记录。
     */
    private SignRecordDTO findSigned(SignReq req, boolean loggedIn, WebOperator operator) {
        ListReq listReq = ListReq.builder().agreementId(req.getAgreementId()).build();
        if (loggedIn) {
            listReq.setAccountId(operator.getOperatorId());
        } else {
            Zssert.checkStringNotEmpty(req.getSignFingerprint(), "匿名签署时设备指纹不能为空");
            listReq.setSignFingerprint(req.getSignFingerprint());
        }
        return list(listReq).stream().findFirst().orElse(null);
    }

    @Override
    public IPage<SignRecordDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<AgreementSignRecord> wrapper = req.toQueryWrapper();
        IPage<AgreementSignRecord> page = page(PageConverter.toMybatis(req, AgreementSignRecord.class), wrapper);
        return page.convert(beanConverter::fromSignRecord);
    }

    @Override
    public List<SignRecordDTO> list(ListReq req) {
        QueryWrapper<AgreementSignRecord> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromSignRecord)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(AgreementSignRecord.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
