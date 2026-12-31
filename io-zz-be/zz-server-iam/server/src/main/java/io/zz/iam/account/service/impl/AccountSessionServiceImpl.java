package io.zz.iam.account.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.iam.account.dao.AccountSessionMapper;
import io.zz.iam.account.entity.AccountSession;
import io.zz.iam.account.event.inner.AccountEventCode;
import io.zz.iam.account.event.inner.payload.AccountSessionUpsertedPayload;
import io.zz.iam.account.service.AccountBeanConverter;
import io.zz.iam.account.service.AccountSessionService;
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

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountSessionServiceImpl extends ServiceImpl<AccountSessionMapper, AccountSession>
        implements AccountSessionService {

    private final EventProducer eventProducer;
    private final AccountBeanConverter accountBeanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        AccountSession accountSession = req.getAccountSession();
        Zssert.checkNonNull(accountSession, "会话不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于判断是否有实际变更、以及事件 oldValue
        AccountSessionDTO exist = Optional.ofNullable(accountSession.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (accountSession.getId() == null) {
            // 新增会话（登录流程写入）：登录信息必须完整
            Zssert.checkNonNull(accountSession.getAccountId(), "账号ID不能为空");
            Zssert.checkStringNotEmpty(accountSession.getAccountName(), "账户名不能为空");
            Zssert.checkNonNull(accountSession.getLoginType(), "登录方式不能为空");
            if (accountSession.getStatus() == null) {
                accountSession.setStatus(AccountSession.Status.LOGGED_IN);
            }
            accountSession.setCreator(req.getOperator().getOperatorName());
            accountSession.setCreatorId(req.getOperator().getOperatorId());
            accountSession.setModifier(req.getOperator().getOperatorName());
            accountSession.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(accountSession);
        } else {
            if (exist != null
                    && exist.getStatus() == AccountSession.Status.LOGGED_IN
                    && accountSession.getStatus() == AccountSession.Status.LOGGED_OUT) {
                accountSession.setLogoutTime(LocalDateTime.now());
            }
            // 更新（如强制退出、刷新）：除 id 外均为 null 时会出现 SQL 异常，需先判空
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(accountSession, "id");
            accountSession.setModifier(req.getOperator().getOperatorName());
            accountSession.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(accountSession);
        }

        AccountSessionDTO upserted = list(ListReq.builder().id(accountSession.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(AccountEventCode.SESSION_UPSERTED,
                    AccountSessionUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .session(upserted)
                .build();
    }

    @Override
    public IPage<AccountSessionDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<AccountSession> wrapper = req.toQueryWrapper();
        IPage<AccountSession> page = page(PageConverter.toMybatis(req, AccountSession.class), wrapper);
        return page.convert(accountBeanConverter::fromAccountSession);
    }

    @Override
    public List<AccountSessionDTO> list(ListReq req) {
        QueryWrapper<AccountSession> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(accountBeanConverter::fromAccountSession)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        QueryWrapper<AccountSession> wrapper = req.toQueryWrapper();
        return SimpleStatHelper.stat(AccountSession.class, baseMapper, wrapper, req.getStat());
    }
}
