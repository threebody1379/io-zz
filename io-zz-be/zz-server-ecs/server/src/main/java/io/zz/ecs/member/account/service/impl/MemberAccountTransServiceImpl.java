package io.zz.ecs.member.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.account.dao.MemberAccountTransMapper;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.ecs.member.account.service.BeanConverter;
import io.zz.ecs.member.account.service.MemberAccountTransService;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 账户流水：查询走标准分页/列表/统计；写入只有 record（append-only，仅供账户处理器调用）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAccountTransServiceImpl extends ServiceImpl<MemberAccountTransMapper, MemberAccountTrans> implements MemberAccountTransService {

    private final BeanConverter beanConverter;

    @Override
    public IPage<MemberAccountTransDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberAccountTrans> wrapper = req.toQueryWrapper();
        IPage<MemberAccountTrans> page = page(PageConverter.toMybatis(req, MemberAccountTrans.class), wrapper);

        IPage<MemberAccountTransDTO> res = page.convert(beanConverter::fromMemberAccountTrans);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        return res;
    }

    @Override
    public List<MemberAccountTransDTO> list(ListReq req) {
        QueryWrapper<MemberAccountTrans> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        return list(wrapper).stream()
                .map(beanConverter::fromMemberAccountTrans)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberAccountTrans.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public boolean existsByBiz(Long accountId, String bizType, String bizNo) {
        if (!StringUtils.hasText(bizNo)) {
            return false;
        }
        return lambdaQuery()
                .eq(MemberAccountTrans::getAccountId, accountId)
                .eq(bizType != null, MemberAccountTrans::getBizType, bizType)
                .eq(MemberAccountTrans::getBizNo, bizNo)
                .exists();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public MemberAccountTransDTO record(RecordReq req) {
        Zssert.checkNonNull(req.getAccountId(), "账户不能为空");
        Zssert.checkNonNull(req.getDirection(), "交易方向不能为空");
        Zssert.checkNonNull(req.getAmount(), "交易金额不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        MemberAccountTrans trans = MemberAccountTrans.builder()
                .memberId(req.getMemberId())
                .accountId(req.getAccountId())
                .transNo(req.getTransNo())
                .bizType(req.getBizType())
                .bizNo(req.getBizNo())
                .direction(req.getDirection())
                .amount(req.getAmount())
                .afterAvailable(Optional.ofNullable(req.getAfter()).map(MemberAccountTrans.AmountSnapshot::getAvailable).orElse(null))
                .afterFrozen(Optional.ofNullable(req.getAfter()).map(MemberAccountTrans.AmountSnapshot::getFrozen).orElse(null))
                .afterTotal(Optional.ofNullable(req.getAfter()).map(MemberAccountTrans.AmountSnapshot::getTotal).orElse(null))
                .summary(req.getSummary())
                .remark(req.getRemark())
                .transTime(LocalDateTime.now())
                .creator(req.getOperator().getOperatorName())
                .creatorId(req.getOperator().getOperatorId())
                .build();
        save(trans);
        return beanConverter.fromMemberAccountTrans(trans);
    }
}
