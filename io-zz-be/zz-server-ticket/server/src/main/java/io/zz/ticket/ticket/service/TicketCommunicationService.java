package io.zz.ticket.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.ticket.ticket.entity.TicketCommunication;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * 工单沟通记录服务：请求/返回模型定义在接口内部，Controller 只定义 HTTP 请求体并 toReq() 转换。
 */
public interface TicketCommunicationService {

    IPage<TicketCommunicationDTO> page(PageReq pageReq);

    List<TicketCommunicationDTO> list(ListReq listReq);

    TicketCommunicationDTO detail(Long id);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 工单ID（精确匹配） */
        Long ticketId;

        /** 沟通方式（精确匹配） */
        TicketCommunication.Type type;

        /** 沟通方向（精确匹配） */
        TicketCommunication.Direction direction;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<TicketCommunication, Long>> orderByAsc;

        public QueryWrapper<TicketCommunication> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, TicketCommunication.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;

        @CriteriaField(ignore = true)
        Integer pageSize;

        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        TicketCommunication communication;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        TicketCommunicationDTO communication;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class TicketCommunicationDTO extends TicketCommunication {
    }
}
