package io.zz.sns.external.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.external.dao.ApiLogMapper;
import io.zz.sns.external.dao.AccountMapper;
import io.zz.sns.external.entity.ApiLog;
import io.zz.sns.external.service.ApiLogService;
import io.zz.sns.external.service.BeanConverter;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ApiLogServiceImpl extends ServiceImpl<ApiLogMapper, ApiLog> implements ApiLogService {

    private final AccountMapper accountMapper;
    private final BeanConverter beanConverter;

    @Override
    public void record(RecordReq req) {
        Zssert.checkNonNull(req, "调用日志不能为空");
        Zssert.checkNonNull(req.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Zssert.checkNonNull(req.getPlatform(), ResultCode.INVALID_PARAMS, "平台不能为空");
        Zssert.checkStringNotEmpty(req.getApi(), ResultCode.INVALID_PARAMS, "接口标识不能为空");

        // 内部任务无登录上下文时按系统操作人归档，避免 NOT NULL 列写入 null
        WebOperator operator = req.getOperator() == null
                || StringUtils.isBlank(req.getOperator().getOperatorName())
                ? WebOperator.SYS : req.getOperator();

        ApiLog entity = ApiLog.builder()
                .platform(req.getPlatform())
                .accountId(req.getAccountId())
                .api(req.getApi())
                .requestSummary(StringUtils.abbreviate(req.getRequestSummary(), 512))
                .status(req.getStatus() == null ? ApiLog.Status.SUCCESS : req.getStatus())
                .costMs(req.getCostMs() == null ? 0 : req.getCostMs())
                .error(StringUtils.abbreviate(req.getError(), 1024))
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        save(entity);
    }

    @Override
    public IPage<ApiLogDTO> page(PageReq req) {
        checkAccount(req.getAccountId());
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, ApiLog.class), req.toQueryWrapper())
                .convert(beanConverter::fromApiLog);
    }

    @Override
    public List<ApiLogDTO> list(ListReq req) {
        checkAccount(req.getAccountId());
        QueryWrapper<ApiLog> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        return list(wrapper).stream().map(beanConverter::fromApiLog).toList();
    }

    /** 无 tenant_id 子表：以本表为入口查询前必须经父账号确认归属（父表查询自带租户过滤） */
    private void checkAccount(Long accountId) {
        Zssert.checkNonNull(accountId, ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Zssert.checkNonNull(accountMapper.selectById(accountId), ResultCode.ENTITY_NOT_FOUND, "账号不存在");
    }
}
