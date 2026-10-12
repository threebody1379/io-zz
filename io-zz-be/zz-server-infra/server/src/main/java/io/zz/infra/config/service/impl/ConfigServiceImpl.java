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
import io.zz.infra.config.event.inner.payload.ConfigUpsertedPayload;
import io.zz.infra.config.service.ConfigBeanConverter;
import io.zz.infra.config.service.ConfigService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.cloud.vo.ConfigDict;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigServiceImpl extends ServiceImpl<ConfigMapper, Config> implements ConfigService {

    private final EventProducer eventProducer;
    private final ConfigBeanConverter configBeanConverter;
    private final ConfigValueMapper configValueMapper;
    private final ConfigMapper configMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Config config = req.getConfig();
        Zssert.checkNonNull(config, "配置不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        ConfigDTO exist = Optional.ofNullable(config.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        // 服务名全局唯一（新增或修改 servername 时校验，排除自身）
        if (StringUtils.isNotBlank(config.getServername())) {
            long cnt = count(Wrappers.<Config>lambdaQuery()
                    .eq(Config::getServername, config.getServername())
                    .ne(config.getId() != null, Config::getId, config.getId()));
            Zssert.isTrue(cnt == 0, ResultCode.INVALID_PARAMS, "服务名配置已存在");
        }

        boolean isChanged;
        if (config.getId() == null) {
            Zssert.checkStringNotEmpty(config.getServername(), "服务名不能为空");
            Zssert.checkNonNull(config.getType(), "结构类型不能为空");
            if (config.getStatus() == null) {
                config.setStatus(EnableEnum.ENABLE);
            }
            // 水位由配置项变更驱动（见 ConfigValueServiceImpl），新增配置从 0 开始，忽略调用方传入
            config.setWatermark(0L);

            config.setCreator(req.getOperator().getOperatorName());
            config.setCreatorId(req.getOperator().getOperatorId());
            config.setModifier(req.getOperator().getOperatorName());
            config.setModifierId(req.getOperator().getOperatorId());

            isChanged = true;
            save(config);
        } else {
            Zssert.check(exist != null, ResultCode.ENTITY_NOT_FOUND, "配置不存在");
            // 结构类型决定配置项的组织方式，已有配置项时不许改，避免层级关系错乱
            if (config.getType() != null && config.getType() != exist.getType()) {
                long valueCnt = configValueMapper.selectCount(Wrappers.<ConfigValue>lambdaQuery()
                        .eq(ConfigValue::getConfigId, config.getId())
                        .last("limit 1"));
                Zssert.isTrue(valueCnt == 0, ResultCode.INVALID_PARAMS, "配置下已有配置项，不能修改结构类型");
            }

            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(config, "id");
            config.setModifier(req.getOperator().getOperatorName());
            config.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(config);
        }

        ConfigDTO upserted = list(ListReq.builder().id(config.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(ConfigEventCode.CONFIG_UPSERTED,
                    ConfigUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .config(upserted)
                .build();
    }

    @Override
    public IPage<ConfigDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Config> wrapper = req.toQueryWrapper();
        IPage<Config> page = page(PageConverter.toMybatis(req, Config.class), wrapper);

        IPage<ConfigDTO> res = page.convert(configBeanConverter::fromConfig);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<ConfigDTO> list(ListReq req) {
        QueryWrapper<Config> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<ConfigDTO> list = list(wrapper).stream()
                .map(configBeanConverter::fromConfig)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    @Override
    public ConfigDict getIfChanged(String servername, Long version) {
        // 调用方按自身 servername 拉配置。配置水位由 ConfigValue 变更驱动（+1），单调递增，
        // 客户端比较 version 即可判断本地缓存是否需要刷新。
        Config config = list(Wrappers.<Config>lambdaQuery()
                        .eq(Config::getStatus, EnableEnum.ENABLE)
                        .eq(Config::getServername, servername)
                        .last("limit 1"))
                .stream().findFirst().orElse(null);
        long current = Optional.ofNullable(config).map(Config::getWatermark).orElse(0L);
        long client = Optional.ofNullable(version).orElse(0L);
        if (config == null || client >= current) {
            // 无变化或配置不存在：返回 null，TimerRefreshCache 据此保留旧缓存，避免被空值覆盖
            return null;
        }
        List<ConfigValue> configValues = configValueMapper.selectList(Wrappers.<ConfigValue>lambdaQuery()
                .eq(ConfigValue::getStatus, EnableEnum.ENABLE)
                .eq(ConfigValue::getConfigId, config.getId())
                .last("limit 100000"));
        List<ConfigDict.ConfigValue> values = configValues.stream()
                .map(this::toConfigValue)
                .collect(Collectors.toList());
        return ConfigDict.builder()
                .version(current)
                .values(values)
                .build();
    }

    private ConfigDict.ConfigValue toConfigValue(ConfigValue configValue) {
        ConfigDict.ConfigValue.ValueType valueType = configValue.getValueType() == null
                ? ConfigDict.ConfigValue.ValueType.TEXT
                : ConfigDict.ConfigValue.ValueType.valueOf(configValue.getValueType().name());
        return ConfigDict.ConfigValue.builder()
                .code(configValue.getCode())
                .value(configValue.getValue())
                .valueType(valueType)
                .build();
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     */
    private void assemble(List<ConfigDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> configIds = records.stream().map(Config::getId).collect(Collectors.toSet());
        if (BooleanUtils.isTrue(req.getNeedValues())) {
            Map<Long, List<ConfigValue>> values = configValueMapper.selectList(Wrappers.<ConfigValue>lambdaQuery()
                            .in(ConfigValue::getConfigId, configIds)
                            .last("limit 10000")
                            .orderByAsc(ConfigValue::getPriority)
                            .orderByAsc(ConfigValue::getId)).stream()
                    .collect(Collectors.groupingBy(ConfigValue::getConfigId));
            records.forEach(e -> e.setValues(values.get(e.getId())));
        }
    }
}
