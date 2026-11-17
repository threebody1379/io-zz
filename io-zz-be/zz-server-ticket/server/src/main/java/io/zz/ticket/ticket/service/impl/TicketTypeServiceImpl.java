package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.ticket.ticket.dao.TicketTypeMapper;
import io.zz.ticket.ticket.entity.TicketType;
import io.zz.ticket.ticket.service.TicketCategoryService;
import io.zz.ticket.ticket.service.TicketTypeBeanConverter;
import io.zz.ticket.ticket.service.TicketTypeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class TicketTypeServiceImpl extends ServiceImpl<TicketTypeMapper, TicketType>
        implements TicketTypeService {

    private final TicketTypeBeanConverter beanConverter;
    private final TicketCategoryService ticketCategoryService;

    @Override
    public IPage<TicketTypeDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("sort__ASC", "id__ASC"));
        }
        QueryWrapper<TicketType> wrapper = req.toQueryWrapper();
        IPage<TicketType> page = page(PageConverter.toMybatis(req, TicketType.class), wrapper);
        return page.convert(beanConverter::fromType);
    }

    @Override
    public List<TicketTypeDTO> list(ListReq req) {
        QueryWrapper<TicketType> wrapper = req.toQueryWrapper()
                .last("limit " + (req.getLimitSize() == null ? 1000 : req.getLimitSize()));
        return list(wrapper).stream().map(beanConverter::fromType).toList();
    }

    @Override
    public TicketTypeDTO detail(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "ID不能为空");
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @Override
    public TicketTypeDTO findByCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return list(ListReq.builder()
                        .code(code)
                        .status(EnableEnum.ENABLE)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(TicketType.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        TicketType type = req.getType();
        Zssert.checkNonNull(type, ResultCode.INVALID_PARAMS, "工单类型不能为空");
        Zssert.checkNonNull(req.getOperator(), ResultCode.INVALID_PARAMS, "操作人不能为空");
        Zssert.checkStringNotEmpty(type.getCode(), ResultCode.INVALID_PARAMS, "类型编码不能为空");
        Zssert.checkStringNotEmpty(type.getName(), ResultCode.INVALID_PARAMS, "类型名称不能为空");
        Zssert.checkNonNull(type.getCategoryId(), ResultCode.INVALID_PARAMS, "工单分类不能为空");
        Zssert.check(ticketCategoryService.exists(type.getCategoryId()),
                ResultCode.INVALID_PARAMS, "工单分类不存在");
        Zssert.isTrue(type.getDefaultDispatchStrategy() == null
                        || TicketType.DISPATCH_MANUAL.equals(type.getDefaultDispatchStrategy())
                        || TicketType.DISPATCH_LEAST_LOAD.equals(type.getDefaultDispatchStrategy()),
                ResultCode.INVALID_PARAMS, "不支持的默认分配策略");
        if (type.getDefaultPriority() == null) {
            type.setDefaultPriority(io.zz.ticket.ticket.entity.Ticket.Priority.NORMAL);
        }
        if (type.getDefaultDispatchStrategy() == null) {
            type.setDefaultDispatchStrategy(TicketType.DISPATCH_MANUAL);
        }
        if (type.getStatus() == null) {
            type.setStatus(EnableEnum.ENABLE);
        }
        if (type.getSort() == null) {
            type.setSort(0);
        }

        long count = count(Wrappers.<TicketType>lambdaQuery()
                .eq(TicketType::getCode, type.getCode())
                .ne(type.getId() != null, TicketType::getId, type.getId()));
        Zssert.isTrue(count == 0, ResultCode.INVALID_PARAMS,
                "工单类型编码[" + type.getCode() + "]已存在");

        type.setModifier(req.getOperator().getOperatorName());
        type.setModifierId(req.getOperator().getOperatorId());
        if (type.getId() == null) {
            type.setCreator(req.getOperator().getOperatorName());
            type.setCreatorId(req.getOperator().getOperatorId());
            save(type);
        } else {
            Zssert.isTrue(MybatisPlusHelper.nonNullContent(type, "id"),
                    ResultCode.INVALID_PARAMS, "工单类型不能为空");
            updateById(type);
        }

        TicketTypeDTO newValue = detail(type.getId());
        return UpsertDTO.builder().type(newValue).build();
    }
}
