package io.zz.ecs.tms.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.tms.dao.LogisticsSupplierMapper;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.ecs.tms.entity.config.ILogisticsProviderConfig;
import io.zz.ecs.tms.provider.LogisticsProviderRegistry;
import io.zz.ecs.tms.service.BeanConverter;
import io.zz.ecs.tms.service.LogisticsSupplierService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 物流供应商维护：编码唯一且创建后不可变，创建时留空由系统生成（雪花 ID）。
 * <p>
 * 档案变更不发事件：供应商是基础资料，只有物流单变更才对外广播。
 * 入库前按 {@code type.getConfigClass()} 反序列化并校验 ext 接入参数（参考 MemberBenefitRule / PayChannel）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogisticsSupplierServiceImpl extends ServiceImpl<LogisticsSupplierMapper, LogisticsSupplier>
        implements LogisticsSupplierService {

    private final BeanConverter beanConverter;
    private final LogisticsProviderRegistry logisticsProviderRegistry;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        LogisticsSupplier supplier = req.getSupplier();
        Zssert.checkNonNull(supplier, "物流供应商不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于编码保持不可变
        LogisticsSupplierDTO exist = Optional.ofNullable(supplier.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (supplier.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "物流供应商不存在");
        }

        // 支持 SF / MOCK；更新未传类型时沿用库中类型
        if (supplier.getType() == null) {
            supplier.setType(exist == null ? LogisticsSupplier.Type.SF : exist.getType());
        }
        // 模拟承运商只在适配器已装配时才能新建：MockLogisticsProvider 由 @ConditionalOnProperty 控制，
        // 未开启时建出的档案永远无法发货 / 查状态，与 PayChannelServiceImpl 的 MOCK 处理保持一致
        if (exist == null && supplier.getType() == LogisticsSupplier.Type.MOCK
                && !logisticsProviderRegistry.supportedTypes().contains(LogisticsSupplier.Type.MOCK)) {
            throw ResultCode.INVALID_PARAMS.toException(
                    "模拟承运商未在当前环境启用（需配置 tms.mock-provider.enabled=true）");
        }
        checkConfig(supplier, exist);

        if (supplier.getId() == null) {
            if (StringUtils.isBlank(supplier.getCode())) {
                supplier.setCode(IdWorker.getIdStr(LogisticsSupplier.class));
            } else {
                Zssert.check(count(Wrappers.<LogisticsSupplier>lambdaQuery()
                                .eq(LogisticsSupplier::getCode, supplier.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "物流供应商编码[{}]已存在", supplier.getCode());
            }
            if (supplier.getPriority() == null) {
                supplier.setPriority(0);
            }
            if (supplier.getStatus() == null) {
                supplier.setStatus(EnableEnum.ENABLE);
            }
            supplier.setCreator(req.getOperator().getOperatorName());
            supplier.setCreatorId(req.getOperator().getOperatorId());
            supplier.setModifier(req.getOperator().getOperatorName());
            supplier.setModifierId(req.getOperator().getOperatorId());
            if (supplier.getOrgId() == null) {
                supplier.setOrgId(req.getOperator().getOperatorOrgId());
                supplier.setOrgName(req.getOperator().getOperatorOrgName());
            }
            save(supplier);
        } else {
            // 编码创建后不可变
            supplier.setCode(exist.getCode());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(supplier, "id");
            supplier.setModifier(req.getOperator().getOperatorName());
            supplier.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(supplier);
            }
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<LogisticsSupplier> nullUpdater = Wrappers.<LogisticsSupplier>update()
                        .eq("id", supplier.getId());
                req.getUpdateNullFields().forEach(field ->
                        nullUpdater.set(EntityColumnUtils.columnOf(LogisticsSupplier.class, field), null));
                update(nullUpdater);
            }
        }

        LogisticsSupplierDTO upserted = list(ListReq.builder().id(supplier.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .supplier(upserted)
                .build();
    }

    /**
     * 接入参数校验：按 type 的 configClass 把 ext JSON 反序列化成对应参数类，再调用其 check()。
     * 更新未传 ext 时沿用库中参数，不重复校验；反序列化失败视为参数格式错误。
     */
    private void checkConfig(LogisticsSupplier supplier, LogisticsSupplierDTO exist) {
        if (supplier.getExt() == null && exist != null) {
            return;
        }
        Zssert.checkNonNull(supplier.getExt(), "物流供应商接入参数不能为空");
        ILogisticsProviderConfig config;
        try {
            config = JsonUtil.convert(supplier.getExt(), supplier.getType().getConfigClass());
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("物流供应商接入参数格式错误");
        }
        Zssert.checkNonNull(config, "物流供应商接入参数不能为空");
        config.check();
    }

    @Override
    public Set<LogisticsSupplier.Type> supportedProviderTypes() {
        return logisticsProviderRegistry.supportedTypes();
    }

    @Override
    public List<LogisticsSupplier.Type> enabledTypes() {
        Set<LogisticsSupplier.Type> supported = logisticsProviderRegistry.supportedTypes();
        // list 默认按 priority、id 升序；只认启用且适配器已装配的档案，租户隔离由查询插件负责
        return list(ListReq.builder()
                        .status(EnableEnum.ENABLE)
                        .limitSize(200)
                        .build())
                .stream()
                .map(LogisticsSupplier::getType)
                .filter(Objects::nonNull)
                .filter(supported::contains)
                .distinct()
                .toList();
    }

    @Override
    public LogisticsSupplier.Type defaultType() {
        return enabledTypes().stream().findFirst().orElse(LogisticsSupplier.Type.SF);
    }

    @Override
    public IPage<LogisticsSupplierDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<LogisticsSupplier> wrapper = req.toQueryWrapper();
        IPage<LogisticsSupplier> page = page(PageConverter.toMybatis(req, LogisticsSupplier.class), wrapper);
        return page.convert(beanConverter::fromLogisticsSupplier);
    }

    @Override
    public List<LogisticsSupplierDTO> list(ListReq req) {
        QueryWrapper<LogisticsSupplier> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(LogisticsSupplier::getPriority).orderByAsc(LogisticsSupplier::getId);
        }
        return list(wrapper).stream()
                .map(beanConverter::fromLogisticsSupplier)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(LogisticsSupplier.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
