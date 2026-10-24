package io.zz.ecs.member.account.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 账户流水：只追加不修改，无 upsert。
 * record 仅提供给账户处理器调用（process 事务内）。
 */
public interface MemberAccountTransService {

    IPage<MemberAccountTransDTO> page(PageReq pageReq);

    List<MemberAccountTransDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 幂等校验：同一账户同一业务单是否已存在流水
     */
    boolean existsByBiz(Long accountId, String bizType, String bizNo);

    /**
     * 记录一条账户流水（仅账户处理器调用）。
     */
    MemberAccountTransDTO record(RecordReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        Long memberId;
        Long accountId;
        String transNo;
        String bizNo;
        String bizType;
        MemberAccountTrans.Direction direction;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<MemberAccountTrans, Long>> orderByAsc;

        public QueryWrapper<MemberAccountTrans> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MemberAccountTrans.class);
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

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RecordReq {
        Long accountId;
        Long memberId;
        String transNo;
        String bizType;
        String bizNo;
        MemberAccountTrans.Direction direction;
        java.math.BigDecimal amount;
        /** 交易前账户金额快照 */
        MemberAccountTrans.AmountSnapshot beforeSnapshot;
        /** 交易后账户金额快照 */
        MemberAccountTrans.AmountSnapshot afterSnapshot;
        String summary;
        String remark;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberAccountTransDTO extends MemberAccountTrans {
    }
}
