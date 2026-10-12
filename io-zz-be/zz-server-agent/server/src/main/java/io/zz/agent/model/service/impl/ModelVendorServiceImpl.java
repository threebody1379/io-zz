package io.zz.agent.model.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.model.dao.ModelVendorMapper;
import io.zz.agent.model.entity.ModelVendor;
import io.zz.agent.model.event.inner.ModelEventCode;
import io.zz.agent.model.event.inner.payload.ModelVendorUpsertedPayload;
import io.zz.agent.model.service.ModelBeanConverter;
import io.zz.agent.model.service.ModelVendorService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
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
public class ModelVendorServiceImpl extends ServiceImpl<ModelVendorMapper, ModelVendor>
        implements ModelVendorService {

    private final EventProducer eventProducer;
    private final ModelBeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ModelVendor vendor = req.getVendor();
        Zssert.checkNonNull(vendor, "厂商不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        VendorDTO exist = Optional.ofNullable(vendor.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (vendor.getId() == null) {
            Zssert.checkStringNotEmpty(vendor.getCode(), ResultCode.INVALID_PARAMS, "厂商编码不能为空");
            Zssert.checkStringNotEmpty(vendor.getName(), ResultCode.INVALID_PARAMS, "厂商名称不能为空");
            Zssert.check(count(Wrappers.<ModelVendor>lambdaQuery()
                            .eq(ModelVendor::getCode, vendor.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "厂商编码[{}]已存在", vendor.getCode());
            if (vendor.getStatus() == null) {
                vendor.setStatus(EnableEnum.ENABLE);
            }
            vendor.setCreator(req.getOperator().getOperatorName());
            vendor.setCreatorId(req.getOperator().getOperatorId());
            vendor.setModifier(req.getOperator().getOperatorName());
            vendor.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(vendor);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(vendor, "id");
            vendor.setModifier(req.getOperator().getOperatorName());
            vendor.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(vendor);
        }

        VendorDTO upserted = list(ListReq.builder().id(vendor.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(ModelEventCode.MODEL_VENDOR_UPSERTED,
                    ModelVendorUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .vendor(upserted)
                .build();
    }

    @Override
    public IPage<VendorDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ModelVendor> wrapper = req.toQueryWrapper();
        IPage<ModelVendor> page = page(PageConverter.toMybatis(req, ModelVendor.class), wrapper);
        return page.convert(beanConverter::fromVendor);
    }

    @Override
    public List<VendorDTO> list(ListReq req) {
        QueryWrapper<ModelVendor> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromVendor)
                .collect(Collectors.toList());
    }
}
