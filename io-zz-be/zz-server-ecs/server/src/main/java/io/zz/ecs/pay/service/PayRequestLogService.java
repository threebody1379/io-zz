package io.zz.ecs.pay.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.pay.entity.PayRequestLog;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 支付渠道请求日志：请求渠道（REQUEST）与渠道通知（CALLBACK）合并一张表，只追加不修改，无 upsert。
 * record 仅提供给支付 / 退款动作在同一业务链路内调用。
 */
public interface PayRequestLogService {

    IPage<PayRequestLogDTO> page(PageReq pageReq);

    List<PayRequestLogDTO> list(ListReq listReq);

    /**
     * 幂等校验：同一日志流水号（CALLBACK 方向即渠道通知ID）是否已记录
     */
    boolean existsByLogNo(String logNo);

    /**
     * 记录一条渠道交互日志（append-only）。
     */
    PayRequestLogDTO record(RecordReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        String logNo;
        PayRequestLog.Direction direction;
        PayRequestLog.Action action;
        String channelCode;
        PayRequestLog.RefType refType;
        String refNo;
        String bizNo;
        String channelOrderNo;
        PayRequestLog.Status status;
        @CriteriaField(field = "createTime", operator = Operator.GE)
        LocalDateTime createTimeStart;
        @CriteriaField(field = "createTime", operator = Operator.LE)
        LocalDateTime createTimeEnd;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<PayRequestLog, Long>> orderByAsc;

        public QueryWrapper<PayRequestLog> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, PayRequestLog.class);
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
    class RecordReq {
        /** 日志流水号：REQUEST 方向为空时后端生成；CALLBACK 方向直接传渠道通知ID */
        String logNo;
        PayRequestLog.Direction direction;
        PayRequestLog.Action action;
        String channelCode;
        PayRequestLog.RefType refType;
        String refNo;
        String bizNo;
        String channelOrderNo;
        /** 渠道接口路径（REQUEST 方向） */
        String path;
        String httpMethod;
        /** 请求内容：REQUEST 方向为我方报文，CALLBACK 方向为渠道通知原文 */
        String request;
        /** 渠道响应报文（REQUEST 方向） */
        String response;
        /** 耗时（毫秒，REQUEST 方向） */
        Long timeCost;
        PayRequestLog.Status status;
        String failedReason;
        Map<String, Object> headers;
        String sourceIp;
        LocalDateTime logTime;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class PayRequestLogDTO extends PayRequestLog {
    }
}
