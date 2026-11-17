package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.ticket.ticket.dao.TicketSlaConfigMapper;
import io.zz.ticket.ticket.entity.Ticket;
import io.zz.ticket.ticket.entity.TicketSlaConfig;
import io.zz.ticket.ticket.event.inner.TicketSlaEventCode;
import io.zz.ticket.ticket.event.inner.payload.TicketSlaConfigUpsertedPayload;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketSlaConfigBeanConverter;
import io.zz.ticket.ticket.service.TicketSlaConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class TicketSlaConfigServiceImpl extends ServiceImpl<TicketSlaConfigMapper, TicketSlaConfig>
        implements TicketSlaConfigService {

    private final TicketSlaConfigBeanConverter beanConverter;
    private final TicketCategoryService ticketCategoryService;
    private final EventProducer eventProducer;

    @Override
    public IPage<TicketSlaConfigDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<TicketSlaConfig> wrapper = req.toQueryWrapper();
        IPage<TicketSlaConfig> page = page(PageConverter.toMybatis(req, TicketSlaConfig.class), wrapper);
        return page.convert(beanConverter::fromConfig);
    }

    @Override
    public List<TicketSlaConfigDTO> list(ListReq req) {
        QueryWrapper<TicketSlaConfig> wrapper = req.toQueryWrapper()
                .last("limit " + (req.getLimitSize() == null ? 1000 : req.getLimitSize()));
        return list(wrapper).stream().map(beanConverter::fromConfig).toList();
    }

    @Override
    public TicketSlaConfigDTO detail(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "ID不能为空");
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(TicketSlaConfig.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public TicketSlaConfig match(Long categoryId, Ticket.Priority priority) {
        List<TicketSlaConfig> configs = list(ListReq.builder()
                .status(EnableEnum.ENABLE)
                .limitSize(1000)
                .build()).stream()
                .map(dto -> (TicketSlaConfig) dto)
                .toList();
        // 精确 → 仅分类 → 仅优先级 → 全默认；同优先级按 id 升序取最先维护的一条
        return configs.stream()
                .filter(c -> Objects.equals(c.getCategoryId(), categoryId)
                        && Objects.equals(c.getPriority(), priority))
                .min(Comparator.comparing(TicketSlaConfig::getId))
                .or(() -> configs.stream()
                        .filter(c -> c.getPriority() == null && Objects.equals(c.getCategoryId(), categoryId))
                        .min(Comparator.comparing(TicketSlaConfig::getId)))
                .or(() -> configs.stream()
                        .filter(c -> c.getCategoryId() == null && Objects.equals(c.getPriority(), priority))
                        .min(Comparator.comparing(TicketSlaConfig::getId)))
                .or(() -> configs.stream()
                        .filter(c -> c.getCategoryId() == null && c.getPriority() == null)
                        .min(Comparator.comparing(TicketSlaConfig::getId)))
                .orElse(null);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        TicketSlaConfig config = req.getConfig();
        Zssert.checkNonNull(config, ResultCode.INVALID_PARAMS, "SLA配置不能为空");
        Zssert.checkNonNull(req.getOperator(), ResultCode.INVALID_PARAMS, "操作人不能为空");
        if (config.getCategoryId() != null) {
            Zssert.check(ticketCategoryService.exists(config.getCategoryId()),
                    ResultCode.INVALID_PARAMS, "工单分类不存在");
        }
        Zssert.isTrue(config.getResponseMinutes() != null && config.getResponseMinutes() > 0,
                ResultCode.INVALID_PARAMS, "响应时限必须大于0");
        Zssert.isTrue(config.getResolveMinutes() != null && config.getResolveMinutes() > 0,
                ResultCode.INVALID_PARAMS, "解决时限必须大于0");
        Zssert.isTrue(config.getWarnPercent() != null
                        && config.getWarnPercent() > 0 && config.getWarnPercent() < 100,
                ResultCode.INVALID_PARAMS, "预警阈值必须在1~99之间");
        Zssert.isTrue(config.getEscalatePercent() != null
                        && config.getEscalatePercent() > config.getWarnPercent()
                        && config.getEscalatePercent() < 100,
                ResultCode.INVALID_PARAMS, "升级阈值必须大于预警阈值且小于100");
        if (config.getStatus() == null) {
            config.setStatus(EnableEnum.ENABLE);
        }

        TicketSlaConfigDTO oldValue = config.getId() == null ? null : detail(config.getId());
        config.setModifier(req.getOperator().getOperatorName());
        config.setModifierId(req.getOperator().getOperatorId());
        if (config.getId() == null) {
            config.setCreator(req.getOperator().getOperatorName());
            config.setCreatorId(req.getOperator().getOperatorId());
            save(config);
        } else {
            Zssert.isTrue(MybatisPlusHelper.nonNullContent(config, "id"),
                    ResultCode.INVALID_PARAMS, "SLA配置不能为空");
            updateById(config);
        }

        TicketSlaConfigDTO newValue = detail(config.getId());
        eventProducer.send(TicketSlaEventCode.TICKET_SLA_CONFIG_UPSERTED,
                TicketSlaConfigUpsertedPayload.builder()
                        .newValue(newValue)
                        .oldValue(oldValue)
                        .build());
        return UpsertDTO.builder().config(newValue).build();
    }
}
