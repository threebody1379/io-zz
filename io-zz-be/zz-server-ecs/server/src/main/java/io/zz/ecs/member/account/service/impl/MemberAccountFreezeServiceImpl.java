package io.zz.ecs.member.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.account.dao.MemberAccountFreezeMapper;
import io.zz.ecs.member.account.entity.MemberAccountFreeze;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.ecs.member.account.service.BeanConverter;
import io.zz.ecs.member.account.service.MemberAccountFreezeService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 冻结记录：查询走标准分页/列表/统计；写入只有 create / updateStatus（仅供账户处理器调用）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAccountFreezeServiceImpl extends ServiceImpl<MemberAccountFreezeMapper, MemberAccountFreeze> implements MemberAccountFreezeService {

    private final BeanConverter beanConverter;

    @Override
    public IPage<MemberAccountFreezeDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberAccountFreeze> wrapper = req.toQueryWrapper();
        IPage<MemberAccountFreeze> page = page(PageConverter.toMybatis(req, MemberAccountFreeze.class), wrapper);

        IPage<MemberAccountFreezeDTO> res = page.convert(beanConverter::fromMemberAccountFreeze);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        return res;
    }

    @Override
    public List<MemberAccountFreezeDTO> list(ListReq req) {
        QueryWrapper<MemberAccountFreeze> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        return list(wrapper).stream()
                .map(beanConverter::fromMemberAccountFreeze)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberAccountFreeze.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public MemberAccountFreeze getFreezing(Long accountId, String bizType, String bizNo) {
        return lambdaQuery()
                .eq(MemberAccountFreeze::getAccountId, accountId)
                .eq(MemberAccountFreeze::getStatus, MemberAccountFreeze.Status.FREEZING)
                .eq(bizType != null, MemberAccountFreeze::getBizType, bizType)
                .eq(MemberAccountFreeze::getBizNo, bizNo)
                .one();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MemberAccountFreezeDTO create(CreateReq req) {
        Zssert.checkNonNull(req.getAccountId(), "账户不能为空");
        Zssert.checkNonNull(req.getAmount(), "冻结金额不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        MemberAccountFreeze freeze = MemberAccountFreeze.builder()
                .memberId(req.getMemberId())
                .accountId(req.getAccountId())
                .freezeNo(req.getFreezeNo())
                .transNo(req.getTransNo())
                .bizType(req.getBizType())
                .bizNo(req.getBizNo())
                .amount(req.getAmount())
                .status(MemberAccountFreeze.Status.FREEZING)
                .summary(req.getSummary())
                .remark(req.getRemark())
                .transTime(LocalDateTime.now())
                .creator(req.getOperator().getOperatorName())
                .creatorId(req.getOperator().getOperatorId())
                .build();
        save(freeze);
        return beanConverter.fromMemberAccountFreeze(freeze);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void updateStatus(Long id, MemberAccountFreeze.Status status, WebOperator operator) {
        Zssert.checkNonNull(id, "冻结记录不能为空");
        Zssert.checkNonNull(status, "冻结状态不能为空");
        Zssert.checkNonNull(operator, "操作人不能为空");
        // DB 级 CAS：只有仍在 FREEZING 的记录可被终结，重复调用 / 并发扣减不能二次改写终态
        Zssert.check(lambdaUpdate()
                        .eq(MemberAccountFreeze::getId, id)
                        .eq(MemberAccountFreeze::getStatus, MemberAccountFreeze.Status.FREEZING)
                        .set(MemberAccountFreeze::getStatus, status)
                        .set(MemberAccountFreeze::getModifier, operator.getOperatorName())
                        .set(MemberAccountFreeze::getModifierId, operator.getOperatorId())
                        .update(),
                ResultCode.INVALID_PARAMS, "冻结记录[%s]已处理，不能重复操作", id);
    }
}
