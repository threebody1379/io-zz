package io.zz.sns.external.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.external.dao.AccountMapper;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.event.inner.AccountEventCode;
import io.zz.sns.external.event.inner.payload.AccountUpsertedPayload;
import io.zz.sns.external.service.AccountService;
import io.zz.sns.external.service.BeanConverter;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptFieldMasker;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountServiceImpl extends ServiceImpl<AccountMapper, Account> implements AccountService {

    /** 建表时仅 config / remark 可空，其余列即使清空也要写空串 */
    private static final Set<String> NULLABLE_FIELDS = Set.of("config", "remark");

    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Account account = req.getAccount();
        Zssert.checkNonNull(account, "账号信息不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于身份字段不可变校验与事件 oldValue
        AccountDTO exist = Optional.ofNullable(account.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        Zssert.check(account.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "账号不存在");

        if (exist == null) {
            Zssert.checkNonNull(account.getPlatform(), ResultCode.INVALID_PARAMS, "平台不能为空");
            Zssert.checkNonNull(account.getAccountType(), ResultCode.INVALID_PARAMS, "账号类型不能为空");
            Zssert.checkStringNotEmpty(account.getPlatformAccountId(), ResultCode.INVALID_PARAMS, "平台账号ID不能为空");
            if (account.getStatus() == null) {
                account.setStatus(EnableEnum.ENABLE);
            }
        } else {
            // 两级标识是账号身份，创建后不可改；否则会与令牌 / 粉丝等子表脱节
            Zssert.check(account.getPlatform() == null || account.getPlatform() == exist.getPlatform(),
                    ResultCode.INVALID_PARAMS, "平台不能修改");
            Zssert.check(account.getAccountType() == null || account.getAccountType() == exist.getAccountType(),
                    ResultCode.INVALID_PARAMS, "账号类型不能修改");
            Zssert.check(account.getPlatformAccountId() == null
                            || account.getPlatformAccountId().equals(exist.getPlatformAccountId()),
                    ResultCode.INVALID_PARAMS, "平台账号ID不能修改");
        }
        checkConfig(account, exist);

        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        req.setUpdateNullFields(nullFields);
        // appSecret 留空表示沿用原凭证；其它 NOT NULL 列由 updateById 写空串清空
        if (StringUtils.isBlank(account.getAppSecret())) {
            account.setAppSecret(null);
        }

        boolean isChanged;
        if (exist == null) {
            account.setCreator(req.getOperator().getOperatorName());
            account.setCreatorId(req.getOperator().getOperatorId());
            account.setModifier(req.getOperator().getOperatorName());
            account.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            try {
                save(account);
            } catch (DuplicateKeyException e) {
                // 并发下「先查后插」拦不住重码，唯一键异常统一翻译成参数错误
                throw ResultCode.INVALID_PARAMS.toException("同租户同平台下该账号ID已存在");
            }
        } else {
            // 除 id 外全 null 时 updateById 拼不出合法 SQL，必须先判空
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(account, "id");
            account.setModifier(req.getOperator().getOperatorName());
            account.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(account);
            if (!nullFields.isEmpty()) {
                UpdateWrapper<Account> nullUpdater = Wrappers.<Account>update().eq("id", account.getId())
                        .set("modifier", req.getOperator().getOperatorName())
                        .set("modifier_id", req.getOperator().getOperatorId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Account.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        AccountDTO upserted = list(ListReq.builder().id(account.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(AccountEventCode.ACCOUNT_UPSERTED,
                    AccountUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder().account(upserted).build();
    }

    /**
     * 按 accountType 把 config 反序列化成对应配置类，校验结构后再落库；
     * 更新未传 config 时沿用库中配置，不重复校验。
     */
    private void checkConfig(Account account, AccountDTO exist) {
        if (account.getConfig() == null) {
            return;
        }
        Account.AccountType type = account.getAccountType() != null
                ? account.getAccountType() : exist == null ? null : exist.getAccountType();
        Zssert.checkNonNull(type, ResultCode.INVALID_PARAMS, "账号类型不能为空");
        try {
            Object parsed = JsonUtil.convert(account.getConfig(), type.getConfigClass());
            Zssert.checkNonNull(parsed, ResultCode.INVALID_PARAMS, "账号配置格式错误");
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("账号配置格式错误");
        }
    }

    @Override
    public IPage<AccountDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<AccountDTO> result = page(PageConverter.toMybatis(req, Account.class), req.toQueryWrapper())
                .convert(beanConverter::fromAccount);
        if (!result.getRecords().isEmpty()) {
            assemble(result.getRecords());
        }
        return result;
    }

    @Override
    public List<AccountDTO> list(ListReq req) {
        QueryWrapper<Account> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<AccountDTO> records = list(wrapper).stream()
                .map(beanConverter::fromAccount)
                .collect(Collectors.toList());
        assemble(records);
        return records;
    }

    /** DTO 是独立副本，可原地打码；事件载荷 / 对外响应均不带 appSecret 明文 */
    private void assemble(List<AccountDTO> records) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        records.forEach(EncryptFieldMasker::mask);
    }
}
