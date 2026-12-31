package io.zz.iam.tenant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.iam.tenant.dao.TenantMapper;
import io.zz.iam.tenant.entity.Tenant;
import io.zz.iam.tenant.event.inner.OrgEventCode;
import io.zz.iam.tenant.event.inner.payload.TenantUpsertedPayload;
import io.zz.iam.tenant.service.OrgBeanConverter;
import io.zz.iam.tenant.service.TenantService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TenantServiceImpl extends ServiceImpl<TenantMapper, Tenant> implements TenantService {

    private final EventProducer eventProducer;
    private final OrgBeanConverter orgBeanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Tenant tenant = req.getTenant();
        Zssert.checkNonNull(tenant, "租户不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(tenant.getName(), "租户名称不能为空");

        TenantDTO exist = Optional.ofNullable(tenant.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (tenant.getId() == null) {
            if (tenant.getCode() != null) {
                Zssert.check(count(Wrappers.<Tenant>lambdaQuery().eq(Tenant::getCode, tenant.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "租户编码[{}]已存在", tenant.getCode());
            }
            tenant.setCreator(req.getOperator().getOperatorName());
            tenant.setCreatorId(req.getOperator().getOperatorId());
            tenant.setModifier(req.getOperator().getOperatorName());
            tenant.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(tenant);
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(tenant, "id");
            tenant.setModifier(req.getOperator().getOperatorName());
            tenant.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(tenant);
        }

        TenantDTO upserted = list(ListReq.builder().id(tenant.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OrgEventCode.TENANT_UPSERTED,
                    TenantUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .tenant(upserted)
                .build();
    }

    @Override
    public IPage<TenantDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Tenant> wrapper = req.toQueryWrapper();
        IPage<Tenant> page = page(PageConverter.toMybatis(req, Tenant.class), wrapper);
        return page.convert(orgBeanConverter::fromTenant);
    }

    @Override
    public List<TenantDTO> list(ListReq req) {
        QueryWrapper<Tenant> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(orgBeanConverter::fromTenant)
                .collect(Collectors.toList());
    }
}
