package io.zz.ecs.member.core.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.member.core.entity.MemberLog;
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
import java.util.Set;

/**
 * 会员领域通用日志（member_log，append-only）：全域留痕的唯一写入口 + 只读查询。
 * <p>
 * 事件 handler / 各业务域写接口统一调用 {@link #record(RecordReq)}，传入 refType / refId 即可，
 * 不在各处直接操作 Mapper；事件驱动写入时传 eventId 做幂等，避免 MQ 重复投递产生重复日志。
 */
public interface MemberLogService {

    IPage<MemberLogDTO> page(PageReq pageReq);

    List<MemberLogDTO> list(ListReq listReq);

    /**
     * 事件幂等校验：该 eventId 是否已落过日志。
     */
    boolean existsByEventId(String eventId);

    /**
     * 记录一条会员领域日志（append-only，唯一写入口）。
     * 传入非空 eventId 且已存在时跳过写入并返回 null。
     */
    MemberLogDTO record(RecordReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        /** 按归属对象类型过滤（不传则跨类型查全部领域日志） */
        MemberLog.RefType refType;
        Long refId;
        @CriteriaField(field = "refId", operator = Operator.IN)
        Set<Long> refIds;
        String refNo;
        String eventId;
        /** 按会员检索其全部领域日志 */
        Long memberId;
        MemberLog.Action action;
        @CriteriaField(field = "logTime", operator = Operator.GE)
        LocalDateTime logTimeStart;
        @CriteriaField(field = "logTime", operator = Operator.LE)
        LocalDateTime logTimeEnd;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<MemberLog, Long>> orderByAsc;

        public QueryWrapper<MemberLog> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MemberLog.class);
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
        /** 归属对象类型（必填） */
        MemberLog.RefType refType;
        /** 归属对象ID（必填） */
        Long refId;
        /** 归属对象业务编码（冗余，便于追溯） */
        String refNo;
        /** 关联会员ID（非会员维度日志可留空，按 0 落库） */
        Long memberId;
        /** 操作类型（必填） */
        MemberLog.Action action;
        /** 变更前状态（非状态类操作留空） */
        String fromStatus;
        /** 变更后状态（非状态类操作留空） */
        String toStatus;
        /** 日志摘要（为空时取操作类型描述） */
        String content;
        /** 日志时间（为空取当前时间） */
        LocalDateTime logTime;
        /** 来源事件ID（事件驱动写入时填，用于幂等；非事件来源留空） */
        String eventId;
        /** 操作人（为空按系统处理） */
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberLogDTO extends MemberLog {
    }
}
