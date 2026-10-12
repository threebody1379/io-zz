package io.zz.infra.config.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.config.dao.ConfigMapper;
import io.zz.infra.config.dao.ConfigValueMapper;
import io.zz.infra.config.entity.Config;
import io.zz.infra.config.entity.ConfigValue;
import io.zz.infra.config.event.inner.ConfigEventCode;
import io.zz.infra.config.event.inner.payload.ConfigValueUpsertedPayload;
import io.zz.infra.config.service.ConfigBeanConverter;
import io.zz.infra.config.service.ConfigValueService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 顶级配置项的 parentId 统一为 0，避免 null 参与比较。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigValueServiceImpl extends ServiceImpl<ConfigValueMapper, ConfigValue> implements ConfigValueService {

    private static final Long TOP_PARENT_ID = 0L;
    private static final Integer DEFAULT_PRIORITY = 100;

    private final EventProducer eventProducer;
    private final ConfigBeanConverter configBeanConverter;
    private final ConfigMapper configMapper;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        ConfigValue configValue = req.getConfigValue();
        Zssert.checkNonNull(configValue, "配置项不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        ConfigValueDTO exist = Optional.ofNullable(configValue.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (configValue.getId() == null) {
            checkConfigExists(configValue.getConfigId());
            Zssert.checkStringNotEmpty(configValue.getCode(), "配置项编码不能为空");
            checkCodeUnique(configValue.getConfigId(), configValue.getCode(), null);
            checkParent(configValue.getConfigId(), configValue.getParentId(), null);

            if (configValue.getValueType() == null) {
                configValue.setValueType(ConfigValue.ValueType.TEXT);
            }
            if (configValue.getPriority() == null) {
                configValue.setPriority(DEFAULT_PRIORITY);
            }
            if (configValue.getStatus() == null) {
                configValue.setStatus(EnableEnum.ENABLE);
            }
            configValue.setParentId(Optional.ofNullable(configValue.getParentId()).orElse(TOP_PARENT_ID));

            configValue.setCreator(req.getOperator().getOperatorName());
            configValue.setCreatorId(req.getOperator().getOperatorId());
            configValue.setModifier(req.getOperator().getOperatorName());
            configValue.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(configValue);
        } else {
            Zssert.check(exist != null, ResultCode.ENTITY_NOT_FOUND, "配置项不存在");
            // 已存在的配置项不允许改挂到别的配置下
            Zssert.check(configValue.getConfigId() == null || configValue.getConfigId().equals(exist.getConfigId()),
                    ResultCode.INVALID_PARAMS, "所属配置不能修改");
            // 编码变更时校验同配置下唯一（排除自身）
            if (StringUtils.isNotBlank(configValue.getCode())) {
                checkCodeUnique(exist.getConfigId(), configValue.getCode(), configValue.getId());
            }
            checkParent(exist.getConfigId(), configValue.getParentId(), configValue.getId());

            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(configValue, "id");
            configValue.setModifier(req.getOperator().getOperatorName());
            configValue.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(configValue);
        }

        ConfigValueDTO upserted = list(ListReq.builder().id(configValue.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 配置项变更 → 所属配置水位 +1：调用方可据此判断本地缓存是否需要刷新
            // 用 SQL 自增而非先查后改，避免并发更新互相覆盖
            configMapper.update(null, Wrappers.<Config>lambdaUpdate()
                    .setSql("watermark = watermark + 1")
                    .eq(Config::getId, upserted.getConfigId()));
            eventProducer.send(ConfigEventCode.CONFIG_VALUE_UPSERTED,
                    ConfigValueUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .configValue(upserted)
                .build();
    }

    @Override
    public IPage<ConfigValueDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("priority__ASC", "id__ASC"));
        }
        QueryWrapper<ConfigValue> wrapper = req.toQueryWrapper(applicationContext);
        IPage<ConfigValue> page = page(PageConverter.toMybatis(req, ConfigValue.class), wrapper);

        return page.convert(configBeanConverter::fromConfigValue);
    }

    @Override
    public List<ConfigValueDTO> list(ListReq req) {
        QueryWrapper<ConfigValue> wrapper = req.toQueryWrapper(applicationContext)
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(ConfigValue::getPriority).orderByAsc(ConfigValue::getId);
        }
        return list(wrapper).stream()
                .map(configBeanConverter::fromConfigValue)
                .collect(Collectors.toList());
    }

    @Override
    public List<ConfigValueTreeNodeDTO> tree(TreeReq req) {
        // 树必须限定在某个（些）配置内，否则会把不同配置的配置项混成一棵树
        Zssert.check(req.getConfigId() != null || !CollectionUtils.isEmpty(req.getConfigIds()),
                ResultCode.INVALID_PARAMS, "必须指定所属配置");

        List<ConfigValueTreeNodeDTO> nodes = list(req).stream()
                .map(configBeanConverter::configValueToTree)
                .toList();
        // 顶级取值 parentId 为 0；未指定 rootId 时从顶级开始构建
        return TreeUtils.buildTree(nodes, Optional.ofNullable(req.getRootId()).orElse(TOP_PARENT_ID));
    }

    /**
     * 所属配置必须存在。
     */
    private void checkConfigExists(Long configId) {
        Zssert.checkNonNull(configId, "所属配置不能为空");
        Zssert.isTrue(configMapper.selectCount(Wrappers.<Config>lambdaQuery()
                        .eq(Config::getId, configId)
                        .last("limit 1")) > 0,
                ResultCode.INVALID_PARAMS, "配置不存在");
    }

    /**
     * 同一配置下配置项编码唯一。
     */
    private void checkCodeUnique(Long configId, String code, Long excludeId) {
        if (StringUtils.isBlank(code)) {
            return;
        }
        long cnt = count(Wrappers.<ConfigValue>lambdaQuery()
                .eq(ConfigValue::getConfigId, configId)
                .eq(ConfigValue::getCode, code)
                .ne(excludeId != null, ConfigValue::getId, excludeId));
        Zssert.isTrue(cnt == 0, ResultCode.INVALID_PARAMS, "同一配置下配置项编码已存在");
    }

    /**
     * 父级配置项必须存在且同属一个配置；不允许把自身设为父级（避免成环）。
     */
    private void checkParent(Long configId, Long parentId, Long selfId) {
        if (parentId == null || TOP_PARENT_ID.equals(parentId)) {
            return;
        }
        Zssert.check(!Objects.equals(parentId, selfId), ResultCode.INVALID_PARAMS, "父级不能是自身");
        ConfigValue parent = getById(parentId);
        Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "父级配置项不存在");
        Zssert.check(Objects.equals(parent.getConfigId(), configId),
                ResultCode.INVALID_PARAMS, "父级配置项不属于该配置");
    }
}
