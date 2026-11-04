package io.zz.ecs.member.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.account.dao.MemberAccountMapper;
import io.zz.ecs.member.account.entity.MemberAccount;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.ecs.member.account.event.inner.MemberAccountEventCode;
import io.zz.ecs.member.account.event.inner.payload.MemberAccountUpsertedPayload;
import io.zz.ecs.member.account.processor.MemberAccountProcessor;
import io.zz.ecs.member.account.service.BeanConverter;
import io.zz.ecs.member.account.service.MemberAccountService;
import io.zz.ecs.member.account.service.MemberAccountTransService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 会员账户：upsert 只维护基本信息；金额变更统一走 process -> applyAmount（原子 SQL），
 * 账户行在 process 入口加 for update 行锁，防止并发超扣/超冻。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAccountServiceImpl extends ServiceImpl<MemberAccountMapper, MemberAccount> implements MemberAccountService {

    /**
     * 金额变更动作 -> 原子更新 SQL（{0} 为金额占位符）。
     * 不变量：total = available + frozen。
     * 累计口径：只有 ADD（充值/获得/退款）累加 cumulativeAmount，只增不减。
     */
    private static final Map<ApplyAmountParam.Action, String> AMOUNT_SQL_MAPPER = Map.of(
            ApplyAmountParam.Action.ADD,
            "total_amount = total_amount + {0}, available_amount = available_amount + {0}, cumulative_amount = cumulative_amount + {0}",
            ApplyAmountParam.Action.FREEZE,
            "available_amount = available_amount - {0}, frozen_amount = frozen_amount + {0}",
            ApplyAmountParam.Action.CANCEL_FREEZE,
            "available_amount = available_amount + {0}, frozen_amount = frozen_amount - {0}",
            ApplyAmountParam.Action.SUBTRACT_DIRECT,
            "total_amount = total_amount - {0}, available_amount = available_amount - {0}",
            ApplyAmountParam.Action.SUBTRACT_FREEZE,
            "total_amount = total_amount - {0}, frozen_amount = frozen_amount - {0}"
    );

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final MemberAccountTransService memberAccountTransService;
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MemberAccount account = req.getAccount();
        Zssert.checkNonNull(account, "会员账户不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 金额只能通过 process 变更，upsert 直接改金额一律拒绝
        Zssert.check(account.getTotalAmount() == null, ResultCode.INVALID_PARAMS, "总金额不能直接修改");
        Zssert.check(account.getAvailableAmount() == null, ResultCode.INVALID_PARAMS, "可用金额不能直接修改");
        Zssert.check(account.getFrozenAmount() == null, ResultCode.INVALID_PARAMS, "冻结金额不能直接修改");
        Zssert.check(account.getCumulativeAmount() == null, ResultCode.INVALID_PARAMS, "累计金额不能直接修改");

        MemberAccountDTO exist = Optional.ofNullable(account.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (account.getId() == null) {
            Zssert.checkNonNull(account.getMemberId(), "会员不能为空");
            Zssert.checkNonNull(account.getType(), "账户类型不能为空");
            Zssert.checkStringNotEmpty(account.getName(), "账户名称不能为空");
            // 每个会员同一类型只能有一个账户（不区分状态，避免停用后再开产生重复）
            Zssert.check(lambdaQuery()
                            .eq(MemberAccount::getMemberId, account.getMemberId())
                            .eq(MemberAccount::getType, account.getType())
                            .count() == 0,
                    ResultCode.INVALID_PARAMS, "会员已存在该类型账户");
            account.setStatus(Optional.ofNullable(account.getStatus()).orElse(EnableEnum.ENABLE));
            account.setTotalAmount(BigDecimal.ZERO);
            account.setFrozenAmount(BigDecimal.ZERO);
            account.setAvailableAmount(BigDecimal.ZERO);
            account.setCumulativeAmount(BigDecimal.ZERO);
            account.setCreator(req.getOperator().getOperatorName());
            account.setCreatorId(req.getOperator().getOperatorId());
            account.setModifier(req.getOperator().getOperatorName());
            account.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(account);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "会员账户不存在");
            Zssert.check(account.getMemberId() == null, ResultCode.INVALID_PARAMS, "会员不能修改");
            Zssert.check(account.getType() == null, ResultCode.INVALID_PARAMS, "账户类型不能修改");
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(account, "id");
            account.setModifier(req.getOperator().getOperatorName());
            account.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(account);
        }

        MemberAccountDTO upserted = list(ListReq.builder().id(account.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(MemberAccountEventCode.MEMBER_ACCOUNT_UPSERTED,
                    MemberAccountUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .account(upserted)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MemberAccountProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req.getAction(), "交易动作不能为空");
        Zssert.checkNonNull(req.getAmount(), "交易金额不能为空");
        Zssert.isTrue(req.getAmount().signum() > 0, "交易金额必须大于0");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.check(req.getAccountId() != null || req.getMemberId() != null,
                ResultCode.INVALID_PARAMS, "账户或会员不能为空");
        // 资金动作必须带业务单号：应用层去重与流水幂等唯一键都依赖它，缺失会让重试 / 消息重投重复入账
        if (req.getAction() == MemberAccountProcessor.Action.ADD
                || req.getAction() == MemberAccountProcessor.Action.SUBTRACT) {
            Zssert.checkStringNotEmpty(req.getBizNo(), "资金交易必须携带业务单号");
        }

        // 行锁加载账户，同一事务内的金额变更串行执行，防止并发超扣/超冻
        List<MemberAccount> accounts = lambdaQuery()
                .eq(req.getAccountId() != null, MemberAccount::getId, req.getAccountId())
                .eq(req.getAccountId() == null, MemberAccount::getMemberId, req.getMemberId())
                .eq(req.getAccountId() == null, MemberAccount::getType, req.getAccountType())
                .eq(MemberAccount::getStatus, EnableEnum.ENABLE)
                .last(" for update")
                .list();
        Zssert.check(accounts.size() == 1, ResultCode.ENTITY_NOT_FOUND, "会员账户不存在");
        MemberAccount account = accounts.get(0);

        // 幂等：产生流水的动作（增加/扣减）按业务单号去重；冻结/取消冻结由冻结记录自身保证
        if (StringUtils.hasText(req.getBizNo())
                && (req.getAction() == MemberAccountProcessor.Action.ADD
                || req.getAction() == MemberAccountProcessor.Action.SUBTRACT)) {
            Zssert.check(!memberAccountTransService.existsByBiz(account.getId(), req.getBizType(), req.getBizNo()),
                    ResultCode.INVALID_PARAMS, "该业务单号已存在交易记录");
        }

        String transNo = IdWorker.getIdStr(MemberAccountTrans.class);
        MemberAccountProcessor processor = applicationContext.getBean(
                req.getAction().getBeanName(), MemberAccountProcessor.class);
        MemberAccountProcessor.ProcessContext context = MemberAccountProcessor.ProcessContext.builder()
                .transNo(transNo)
                .account(account)
                .action(req.getAction())
                .amount(req.getAmount())
                .bizType(req.getBizType())
                .bizNo(req.getBizNo())
                .summary(req.getSummary())
                .remark(req.getRemark())
                .operator(req.getOperator())
                .build();
        context.check();
        return processor.process(context);
    }

    /**
     * 批量账户交易：外层加事务，内部依次调用 process 复用单笔逻辑
     * （行锁加载 -> 幂等校验 -> 分发处理器）。
     * 同一事务内任一子交易抛异常都会整体回滚，防止积分账户与余额账户只成功一半。
     */
    @Override
    @Transactional(rollbackFor = Throwable.class)
    public List<MemberAccountProcessor.ProcessResult> processBatch(List<ProcessReq> reqs) {
        if (CollectionUtils.isEmpty(reqs)) {
            return List.of();
        }
        List<MemberAccountProcessor.ProcessResult> results = new ArrayList<>(reqs.size());
        for (ProcessReq req : reqs) {
            results.add(process(req));
        }
        return results;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void initAccounts(Long memberId, WebOperator operator) {
        Zssert.checkNonNull(memberId, "会员不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        Arrays.stream(MemberAccount.Type.values()).forEach(type -> {
            Zssert.check(lambdaQuery()
                            .eq(MemberAccount::getMemberId, memberId)
                            .eq(MemberAccount::getType, type)
                            .count() == 0,
                    ResultCode.INVALID_PARAMS, "会员已存在[" + type.getDesc() + "]");
            MemberAccount account = MemberAccount.builder()
                    .memberId(memberId)
                    .type(type)
                    .name(type.getDesc())
                    .totalAmount(BigDecimal.ZERO)
                    .frozenAmount(BigDecimal.ZERO)
                    .availableAmount(BigDecimal.ZERO)
                    .cumulativeAmount(BigDecimal.ZERO)
                    .status(EnableEnum.ENABLE)
                    .creator(operator.getOperatorName())
                    .creatorId(operator.getOperatorId())
                    .modifier(operator.getOperatorName())
                    .modifierId(operator.getOperatorId())
                    .build();
            save(account);
        });
    }

    @Override
    public AmountDTO applyAmount(Long accountId, ApplyAmountParam param) {
        Zssert.checkNonNull(accountId, "账户不能为空");
        Zssert.checkNonNull(param.getAction(), "金额变更动作不能为空");
        Zssert.checkNonNull(param.getAmount(), "变更金额不能为空");
        Zssert.isTrue(param.getAmount().signum() > 0, "变更金额必须大于0");

        String sql = AMOUNT_SQL_MAPPER.get(param.getAction());
        Zssert.checkNonNull(sql, "不支持的金额变更动作");

        MemberAccount exist = getById(accountId);
        Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "会员账户不存在");

        lambdaUpdate().eq(MemberAccount::getId, accountId)
                .setSql(sql, param.getAmount())
                .update();

        MemberAccount fresh = getById(accountId);
        return AmountDTO.builder()
                .oldValue(snapshotOf(exist))
                .newValue(snapshotOf(fresh))
                .build();
    }

    @Override
    public IPage<MemberAccountDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberAccount> wrapper = req.toQueryWrapper();
        IPage<MemberAccount> page = page(PageConverter.toMybatis(req, MemberAccount.class), wrapper);

        IPage<MemberAccountDTO> res = page.convert(beanConverter::fromMemberAccount);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        return res;
    }

    @Override
    public List<MemberAccountDTO> list(ListReq req) {
        QueryWrapper<MemberAccount> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        return list(wrapper).stream()
                .map(beanConverter::fromMemberAccount)
                .toList();
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberAccount.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    private static MemberAccountTrans.AmountSnapshot snapshotOf(MemberAccount account) {
        return MemberAccountTrans.AmountSnapshot.builder()
                .total(Objects.requireNonNullElse(account.getTotalAmount(), BigDecimal.ZERO))
                .available(Objects.requireNonNullElse(account.getAvailableAmount(), BigDecimal.ZERO))
                .frozen(Objects.requireNonNullElse(account.getFrozenAmount(), BigDecimal.ZERO))
                .cumulative(Objects.requireNonNullElse(account.getCumulativeAmount(), BigDecimal.ZERO))
                .build();
    }
}
