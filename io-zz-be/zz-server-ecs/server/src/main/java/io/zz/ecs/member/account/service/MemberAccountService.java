package io.zz.ecs.member.account.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.member.account.entity.MemberAccount;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.ecs.member.account.processor.MemberAccountProcessor;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 会员账户：基本信息 upsert + 账户交易（process）入口。
 * 金额只能通过 process 变更（内部走 applyAmount 原子 SQL），upsert 不允许直接改金额。
 */
public interface MemberAccountService {

    IPage<MemberAccountDTO> page(PageReq pageReq);

    List<MemberAccountDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 账户交易入口：行锁加载账户 -> 幂等校验 -> 按 Action 分发处理器，
     * 处理器负责金额变更与流水/冻结记录落库，整体在一个事务内。
     */
    MemberAccountProcessor.ProcessResult process(ProcessReq req);

    /**
     * 批量账户交易：依次执行单笔交易（process），整体一个事务，任一子交易失败整体回滚。
     * 典型场景：一次业务同时处理积分账户与余额账户（按账户ID或会员+账户类型定位）。
     */
    List<MemberAccountProcessor.ProcessResult> processBatch(List<ProcessReq> reqs);

    /**
     * 会员创建时初始化积分账户与余额账户（金额为 0，后续只能通过 process 变更）。
     */
    void initAccounts(Long memberId, WebOperator operator);

    /**
     * 原子变更账户金额，返回变更前后快照（供处理器写流水）。
     * 调用方必须已持有账户行锁（process 入口统一加锁）。
     */
    AmountDTO applyAmount(Long accountId, ApplyAmountParam param);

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
        MemberAccount.Type type;
        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<MemberAccount, Long>> orderByAsc;

        public QueryWrapper<MemberAccount> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MemberAccount.class);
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
    class UpsertReq {
        MemberAccount account;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        MemberAccountDTO account;
    }

    /**
     * 账户交易请求。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessReq {
        /** 账户ID（与 memberId + accountType 二选一，accountId 优先） */
        Long accountId;
        /** 会员ID（accountId 为空时必填） */
        Long memberId;
        /** 账户类型（accountId 为空时必填） */
        MemberAccount.Type accountType;
        /** 交易动作 */
        MemberAccountProcessor.Action action;
        /** 业务类型 */
        String bizType;
        /** 业务单号（幂等校验用） */
        String bizNo;
        /** 交易金额（恒为正数） */
        BigDecimal amount;
        String summary;
        String remark;
        WebOperator operator;
    }

    /**
     * 金额原子变更参数。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ApplyAmountParam {
        private Action action;
        private BigDecimal amount;

        @Getter
        @AllArgsConstructor
        public enum Action {
            /** 增加总金额与可用金额 */
            ADD("增加"),
            /** 可用金额转冻结金额 */
            FREEZE("冻结"),
            /** 冻结金额转可用金额 */
            CANCEL_FREEZE("取消冻结"),
            /** 扣减总金额与可用金额 */
            SUBTRACT_DIRECT("直接扣减"),
            /** 扣减总金额与冻结金额 */
            SUBTRACT_FREEZE("冻结扣减"),
            ;
            private final String desc;
        }
    }

    /**
     * 金额变更前后快照。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AmountDTO {
        private MemberAccountTrans.AmountSnapshot oldValue;
        private MemberAccountTrans.AmountSnapshot newValue;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberAccountDTO extends MemberAccount {
    }
}
