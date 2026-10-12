package io.zz.agent.model.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.model.dao.ModelCredentialMapper;
import io.zz.agent.model.dao.ModelMapper;
import io.zz.agent.model.entity.ModelVendor;
import io.zz.agent.model.entity.ModelCredential;
import io.zz.agent.model.entity.Model;
import io.zz.agent.model.event.inner.ModelEventCode;
import io.zz.agent.model.event.inner.payload.ModelCredentialUpsertedPayload;
import io.zz.agent.model.service.ModelBeanConverter;
import io.zz.agent.model.service.ModelService;
import io.zz.agent.model.service.ModelCredentialService;
import io.zz.agent.model.service.ModelVendorService;
import io.zz.agent.model.service.vendor.RemoteModelLoader;
import io.zz.agent.model.service.vendor.RemoteModelLoader.RemoteModelMeta;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptFieldMasker;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ModelCredentialServiceImpl extends ServiceImpl<ModelCredentialMapper, ModelCredential> implements ModelCredentialService {

    /** 按协议类型动态取模型列表加载器 Bean，因此需要容器而非固定注入 */
    private final ApplicationContext applicationContext;
    private final EventProducer eventProducer;
    private final ModelBeanConverter beanConverter;
    private final ModelMapper modelMapper;
    private final ModelVendorService vendorService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ModelCredential credential = req.getCredential();
        Zssert.checkNonNull(credential, "凭证不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        ModelCredentialDTO exist = Optional.ofNullable(credential.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (credential.getId() == null) {
            // 编码由服务端生成，不对外暴露（唯一性由 model_credential_code 唯一键兜底）
            credential.setCode(UUIDBuilder.generateShortUuid());
            Zssert.checkStringNotEmpty(credential.getName(), ResultCode.INVALID_PARAMS, "凭证名称不能为空");
            Zssert.checkStringNotEmpty(credential.getApiKey(), ResultCode.INVALID_PARAMS, "ApiKey不能为空");
            Zssert.checkNonNull(credential.getVendorId(), ResultCode.INVALID_PARAMS, "所属厂商不能为空");
            if (credential.getStatus() == null) {
                credential.setStatus(EnableEnum.ENABLE);
            }
            credential.setCreator(req.getOperator().getOperatorName());
            credential.setCreatorId(req.getOperator().getOperatorId());
            credential.setModifier(req.getOperator().getOperatorName());
            credential.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(credential);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(credential, "id");
            credential.setModifier(req.getOperator().getOperatorName());
            credential.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(credential);
        }

        ModelCredentialDTO upserted = list(ListReq.builder().id(credential.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(ModelEventCode.MODEL_CREDENTIAL_UPSERTED,
                    ModelCredentialUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .credential(upserted)
                .build();
    }

    @Override
    public IPage<ModelCredentialDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ModelCredential> wrapper = req.toQueryWrapper();
        IPage<ModelCredential> page = page(PageConverter.toMybatis(req, ModelCredential.class), wrapper);

        IPage<ModelCredentialDTO> res = page.convert(beanConverter::fromModelCredential);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<ModelCredentialDTO> list(ListReq req) {
        QueryWrapper<ModelCredential> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<ModelCredentialDTO> list = list(wrapper).stream()
                .map(beanConverter::fromModelCredential)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    @Override
    public List<RemoteModel> remoteModels(RemoteModelsReq req) {
        Zssert.checkNonNull(req.getCredentialId(), "凭证不能为空");
        ModelCredentialDTO credential = list(ListReq.builder()
                .id(req.getCredentialId())
                .needPlain(true)
                .build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("凭证不存在"));

        ModelVendorService.VendorDTO vendor = vendorService.list(ModelVendorService.ListReq.builder()
                .ids(Set.of(credential.getVendorId())).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("凭证关联的厂商不存在"));

        Zssert.checkStringNotEmpty(credential.getApiKey(), ResultCode.INVALID_PARAMS, "凭证API Key不能为空");

        // 模型列表路径：厂商配置优先，未配置取协议默认值
        String modelsPath = StringUtils.defaultIfBlank(vendor.getModelsPath(), vendor.getProtocolType().getModelsPath());
        RemoteModelMeta meta = RemoteModelMeta.builder()
                .baseUrl(vendor.getBaseUrl())
                .modelsPath(modelsPath)
                .apiKey(credential.getApiKey())
                .build();
        // 地址拼接、「怎么拉、怎么解析」都由协议对应的实现负责
        return resolveLoader(vendor.getProtocolType()).load(meta);
    }

    /**
     * 取协议绑定的模型列表加载器 Bean（协议未声明实现类或实现类没注册成 Bean 时给出明确报错）。
     */
    private RemoteModelLoader resolveLoader(ModelVendor.ProtocolType protocolType) {
        Class<? extends RemoteModelLoader> loaderType = protocolType.getRemoteModelLoader();
        Zssert.checkNonNull(loaderType, ResultCode.INVALID_PARAMS,
                "协议[{}]暂未支持模型列表拉取", protocolType);
        RemoteModelLoader loader = applicationContext.getBeanProvider(loaderType).getIfAvailable();
        Zssert.checkNonNull(loader, ResultCode.INVALID_PARAMS,
                "协议[{}]的模型列表加载器[{}]未注册为 Bean", protocolType, loaderType.getSimpleName());
        return loader;
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<ModelCredentialDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        // apiKey 非明文场景一律脱敏（detail / upsert 通过 needPlain=true 返回明文）
        if (!BooleanUtils.isTrue(req.getNeedPlain())) {
            records.forEach(EncryptFieldMasker::mask);
        }
        Set<Long> credentialIds = records.stream().map(ModelCredential::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedModels())) {
            Map<Long, List<ModelService.ModelDTO>> models = modelMapper
                    .selectList(Wrappers.<Model>lambdaQuery()
                            .in(Model::getCredentialId, credentialIds)
                            .last("limit 10000")
                            .orderByAsc(Model::getId))
                    .stream()
                    .map(beanConverter::fromModel)
                    .collect(Collectors.groupingBy(Model::getCredentialId));
            records.forEach(e -> e.setModels(models.get(e.getId())));
        }
        // 批量装配关联厂商信息，避免循环查库
        Set<Long> vendorIds = records.stream().map(ModelCredential::getVendorId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (!vendorIds.isEmpty()) {
            Map<Long, ModelVendorService.VendorDTO> vendors = vendorService.list(ModelVendorService.ListReq.builder()
                    .ids(vendorIds).build()).stream()
                    .collect(Collectors.toMap(ModelVendor::getId, v -> v));
            records.forEach(e -> e.setVendor(vendors.get(e.getVendorId())));
        }
    }
}
