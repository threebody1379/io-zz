package io.zz.ecs.member.account.processor;

import io.zz.ecs.member.account.entity.MemberAccount;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 会员账户处理器（参考 big-store StoreAccountProcessor，按会员场景精简）：
 * 每个 Action 一个 @Component，由 MemberAccountService.process 按 Action 的 beanName 分发。
 * 金额变更统一走 MemberAccountService.applyAmount（原子 SQL），流水/冻结记录由处理器落库。
 * 所有处理器运行在 process 的事务内，账户行已加 for update 行锁。
 */
public interface MemberAccountProcessor {

    ProcessResult process(ProcessContext context);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ProcessContext {
        /** 交易流水号（process 入口统一生成） */
        private String transNo;
        /** 已加行锁的账户 */
        private MemberAccount account;
        /** 交易动作 */
        private Action action;
        /** 交易金额（恒为正数） */
        private BigDecimal amount;
        /** 业务类型 */
        private String bizType;
        /** 业务单号 */
        private String bizNo;
        /** 摘要 */
        private String summary;
        /** 备注 */
        private String remark;
        private WebOperator operator;

        public void check() {
            BigDecimal amount = getAmount();
            Zssert.checkNonNull(amount, "交易金额不能为空");
            Zssert.isTrue(amount.signum() > 0, "交易金额必须大于0");
            Zssert.checkNonNull(getAccount(), "账户不能为空");
            Zssert.checkNonNull(getOperator(), "操作人不能为空");
        }
    }

    @Getter
    @AllArgsConstructor
    enum Action {
        ADD("增加", "addProcessor"),
        FREEZE("冻结", "freezeProcessor"),
        CANCEL_FREEZE("取消冻结", "cancelFreezeProcessor"),
        SUBTRACT("扣减", "subtractProcessor"),
        ;
        private final String desc;
        private final String beanName;
    }

    @Getter
    @Builder(access = AccessLevel.PRIVATE)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    class ProcessResult {
        private final String transNo;
        private final Long accountId;
        private final MemberAccount.Type accountType;
        private final Object context;

        @Builder.Default
        private final Boolean success = Boolean.TRUE;

        public static ProcessResult success(String transNo, Long accountId, MemberAccount.Type accountType, Object context) {
            return ProcessResult.builder()
                    .transNo(transNo)
                    .accountId(accountId)
                    .accountType(accountType)
                    .context(context)
                    .success(true)
                    .build();
        }
    }
}
