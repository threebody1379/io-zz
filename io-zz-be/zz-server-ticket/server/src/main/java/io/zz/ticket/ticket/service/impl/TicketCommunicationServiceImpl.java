package io.zz.ticket.ticket.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.ticket.ticket.dao.TicketCommunicationMapper;
import io.zz.ticket.ticket.entity.TicketCommunication;
import io.zz.ticket.ticket.service.BeanConverter;
import io.zz.ticket.ticket.service.TicketCommunicationService;
import io.zz.ticket.ticket.service.TicketService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TicketCommunicationServiceImpl extends ServiceImpl<TicketCommunicationMapper, TicketCommunication>
        implements TicketCommunicationService {

    private final BeanConverter beanConverter;
    private final TicketService ticketService;

    @Override
    public IPage<TicketCommunicationDTO> page(PageReq req) {
        QueryWrapper<TicketCommunication> wrapper = req.toQueryWrapper();
        IPage<TicketCommunication> page = page(PageConverter.toMybatis(req, TicketCommunication.class), wrapper);
        return page.convert(beanConverter::fromCommunication);
    }

    @Override
    public List<TicketCommunicationDTO> list(ListReq req) {
        QueryWrapper<TicketCommunication> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        return list(wrapper).stream().map(beanConverter::fromCommunication).toList();
    }

    @Override
    public TicketCommunicationDTO detail(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "ID不能为空");
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        TicketCommunication communication = req.getCommunication();
        Zssert.checkNonNull(communication, ResultCode.INVALID_PARAMS, "沟通记录不能为空");
        Zssert.checkNonNull(req.getOperator(), ResultCode.INVALID_PARAMS, "操作人不能为空");
        Zssert.checkNonNull(communication.getTicketId(), ResultCode.INVALID_PARAMS, "工单ID不能为空");
        Zssert.isTrue(ticketService.exists(communication.getTicketId()),
                ResultCode.ENTITY_NOT_FOUND, "工单不存在");
        Zssert.checkStringNotEmpty(communication.getContent(), ResultCode.INVALID_PARAMS, "沟通内容不能为空");
        if (communication.getType() == null) {
            communication.setType(TicketCommunication.Type.OTHER);
        }
        if (communication.getDirection() == null) {
            communication.setDirection(TicketCommunication.Direction.OUT);
        }
        if (communication.getCommunicateTime() == null) {
            communication.setCommunicateTime(LocalDateTime.now());
        }

        communication.setModifier(req.getOperator().getOperatorName());
        communication.setModifierId(req.getOperator().getOperatorId());
        if (communication.getId() == null) {
            communication.setCreator(req.getOperator().getOperatorName());
            communication.setCreatorId(req.getOperator().getOperatorId());
            save(communication);
        } else {
            Zssert.isTrue(MybatisPlusHelper.nonNullContent(communication, "id"),
                    ResultCode.INVALID_PARAMS, "沟通记录不能为空");
            TicketCommunicationDTO exist = detail(communication.getId());
            Zssert.isTrue(exist.getTicketId().equals(communication.getTicketId()),
                    ResultCode.INVALID_PARAMS, "沟通记录不能跨工单修改");
            updateById(communication);
        }

        return UpsertDTO.builder().communication(detail(communication.getId())).build();
    }
}
