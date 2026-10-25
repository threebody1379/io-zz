package io.zz.ecs.pay.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.pay.dao.PayChannelMapper;
import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.ecs.pay.entity.config.IPayChannelConfig;
import io.zz.ecs.pay.service.PayBeanConverter;
import io.zz.ecs.pay.service.PayChannelService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 支付渠道配置：渠道参数按 type 收敛在 config JSON 中，新增渠道只加配置类与枚举项，不需要改表结构。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayChannelServiceImpl extends ServiceImpl<PayChannelMapper, PayChannel> implements PayChannelService {

    private final PayBeanConverter beanConverter;
    private final List<PayChannelProcessor> processors;

    /** 渠道类型 -> 适配器，启动时按支持类型注册，供按 code 查询时直接取用 */
    private Map<PayChannel.Type, PayChannelProcessor> processorMap = Map.of();

    @PostConstruct
    void initProcessors() {
        processorMap = processors.stream()
                .collect(Collectors.toMap(PayChannelProcessor::supportType, e -> e, (a, b) -> a));
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        PayChannel channel = req.getChannel();
        Zssert.checkNonNull(channel, "支付渠道不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与参数校验兜底
        PayChannelDTO exist = Optional.ofNullable(channel.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);
        Zssert.check(channel.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "支付渠道不存在");

        // 新增必填；更新不允许修改类型与场景
        if (exist == null) {
            Zssert.checkNonNull(channel.getType(), "渠道类型不能为空");
            Zssert.checkNonNull(channel.getScene(), "支付场景不能为空");
        } else {
            Zssert.check(channel.getType() == null || channel.getType() == exist.getType(),
                    ResultCode.INVALID_PARAMS, "渠道类型不能修改");
            Zssert.check(channel.getScene() == null || channel.getScene() == exist.getScene(),
                    ResultCode.INVALID_PARAMS, "支付场景不能修改");
        }
        checkConfig(channel, exist);

        // 模拟渠道只在适配器已装配时才能新建：MockPayChannelProcessor 由 @ConditionalOnProperty 控制，
        // 未开启时适配器不存在，这里再拦一道，避免创建出永远无法使用的渠道配置
        if (exist == null && channel.getType() == PayChannel.Type.MOCK
                && !processorMap.containsKey(PayChannel.Type.MOCK)) {
            throw ResultCode.INVALID_PARAMS.toException(
                    "模拟渠道未在当前环境启用（需配置 pay.mock-channel.enabled=true）");
        }

        // 空串统一视为「未绑定终端」：否则唯一键会把多条空串判为重复
        channel.setTerminalNo(StringUtils.hasText(channel.getTerminalNo()) ? channel.getTerminalNo() : null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(PayChannel::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            channel.setFeature(feature);
        }

        if (channel.getId() == null) {
            Zssert.checkStringNotEmpty(channel.getCode(), "渠道编码不能为空");
            Zssert.checkStringNotEmpty(channel.getName(), "渠道名称不能为空");
            channel.setStatus(Optional.ofNullable(channel.getStatus()).orElse(EnableEnum.ENABLE));
            channel.setPriority(Optional.ofNullable(channel.getPriority()).orElse(0));
            channel.setCreator(req.getOperator().getOperatorName());
            channel.setCreatorId(req.getOperator().getOperatorId());
            channel.setModifier(req.getOperator().getOperatorName());
            channel.setModifierId(req.getOperator().getOperatorId());
            if (channel.getOrgId() == null) {
                channel.setOrgId(req.getOperator().getOperatorOrgId());
                channel.setOrgName(req.getOperator().getOperatorOrgName());
            }
            save(channel);
        } else {
            // 渠道编码是业务识别码，不允许修改
            Zssert.check(channel.getCode() == null || channel.getCode().equals(exist.getCode()),
                    ResultCode.INVALID_PARAMS, "渠道编码不能修改");
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(channel, "id");
            channel.setModifier(req.getOperator().getOperatorName());
            channel.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(channel);
            }
        }

        PayChannelDTO upserted = list(ListReq.builder().id(channel.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .channel(upserted)
                .build();
    }

    @Override
    public IPage<PayChannelDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("priority__DESC", "id__DESC"));
        }
        QueryWrapper<PayChannel> wrapper = req.toQueryWrapper();
        IPage<PayChannel> page = page(PageConverter.toMybatis(req, PayChannel.class), wrapper);

        return page.convert(beanConverter::fromPayChannel);
    }

    @Override
    public List<PayChannelDTO> list(ListReq req) {
        QueryWrapper<PayChannel> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromPayChannel)
                .collect(Collectors.toList());
    }

    @Override
    public PayChannelVO getProcessorByCode(String code) {
        Zssert.checkStringNotEmpty(code, "支付渠道编码不能为空");
        PayChannelDTO channel = list(ListReq.builder().code(code).build()).stream().findFirst()
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("支付渠道[" + code + "]不存在"));
        PayChannelProcessor processor = Optional.ofNullable(processorMap.get(channel.getType()))
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException(
                        "支付渠道类型[%s]暂未接入适配器", channel.getType()));
        return PayChannelVO.builder()
                .channel(channel)
                .processor(processor)
                .build();
    }

    /**
     * 渠道参数校验：按 type 把 config JSON 反序列化成对应参数类，再调用其 {@code check()} 校验，
     * 反序列化失败（缺字段/类型不匹配）直接视为参数格式错误。
     */
    private void checkConfig(PayChannel channel, PayChannelDTO exist) {
        // 更新场景未传 config 时沿用库中参数，无需重复校验
        if (channel.getConfig() == null && exist != null) {
            return;
        }
        Zssert.checkNonNull(channel.getConfig(), "渠道参数不能为空");
        // 更新不允许改类型，未显式传类型时按库中类型解析；新增时 checkTypeAndScene 已保证 type 非空
        PayChannel.Type type = channel.getType() != null ? channel.getType() : exist.getType();
        IPayChannelConfig config;
        try {
            config = JsonUtil.convert(channel.getConfig(), type.getConfigClass());
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("渠道参数格式错误");
        }
        Zssert.checkNonNull(config, "渠道参数不能为空");
        config.check();
    }
}
