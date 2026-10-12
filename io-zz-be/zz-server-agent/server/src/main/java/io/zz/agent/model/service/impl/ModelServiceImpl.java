package io.zz.agent.model.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.model.dao.ModelCredentialMapper;
import io.zz.agent.model.dao.ModelMapper;
import io.zz.agent.model.entity.Model;
import io.zz.agent.model.event.inner.ModelEventCode;
import io.zz.agent.model.event.inner.payload.ModelUpsertedPayload;
import io.zz.agent.model.service.ModelBeanConverter;
import io.zz.agent.model.service.ModelService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ModelServiceImpl extends ServiceImpl<ModelMapper, Model>
        implements ModelService {

    private final EventProducer eventProducer;
    private final ModelBeanConverter beanConverter;
    private final ModelCredentialMapper credentialMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Model model = req.getModel();
        Zssert.checkNonNull(model, "模型不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(model.getCredentialId(), "凭证不能为空");
        Zssert.checkNonNull(credentialMapper.selectById(model.getCredentialId()),
                ResultCode.INVALID_PARAMS, "凭证不存在");

        ModelDTO exist = Optional.ofNullable(model.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getCredentialId(), model.getCredentialId()),
                    ResultCode.INVALID_PARAMS, "凭证不能修改");
        }

        // 特性位基于库中旧值叠加
        if (!CollectionUtils.isEmpty(req.getEnableFeatures()) || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Model::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures())
                    .orElse(Set.of()).toArray(new BitMask[0]));
            model.setFeature(feature);
        }

        boolean isChanged;
        if (model.getId() == null) {
            Zssert.checkStringNotEmpty(model.getCode(), ResultCode.INVALID_PARAMS, "模型编码不能为空");
            Zssert.checkStringNotEmpty(model.getName(), ResultCode.INVALID_PARAMS, "模型名称不能为空");
            Zssert.check(count(Wrappers.<Model>lambdaQuery()
                            .eq(Model::getCredentialId, model.getCredentialId())
                            .eq(Model::getCode, model.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "该凭证下模型编码[{}]已存在", model.getCode());
            if (model.getStatus() == null) {
                model.setStatus(EnableEnum.ENABLE);
            }
            model.setCreator(req.getOperator().getOperatorName());
            model.setCreatorId(req.getOperator().getOperatorId());
            model.setModifier(req.getOperator().getOperatorName());
            model.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(model);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(model, "id");
            model.setModifier(req.getOperator().getOperatorName());
            model.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(model);
        }

        ModelDTO upserted = list(ListReq.builder().id(model.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(ModelEventCode.MODEL_UPSERTED,
                    ModelUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .model(upserted)
                .build();
    }

    @Override
    public IPage<ModelDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Model> wrapper = req.toQueryWrapper();
        IPage<Model> page = page(PageConverter.toMybatis(req, Model.class), wrapper);
        return page.convert(beanConverter::fromModel);
    }

    @Override
    public List<ModelDTO> list(ListReq req) {
        QueryWrapper<Model> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromModel)
                .collect(Collectors.toList());
    }
}
