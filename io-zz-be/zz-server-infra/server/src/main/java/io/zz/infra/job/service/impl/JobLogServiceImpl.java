package io.zz.infra.job.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.job.dao.JobLogMapper;
import io.zz.infra.job.entity.JobLog;
import io.zz.infra.job.service.JobLogBeanConverter;
import io.zz.infra.job.service.JobLogService;
import io.zz.support.common.cloud.JobLogClient;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 任务日志：上报写入 + 管理端查询。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobLogServiceImpl extends ServiceImpl<JobLogMapper, JobLog> implements JobLogService {
    private final JobLogBeanConverter jobLogBeanConverter;

    @Override
    public IPage<JobLogDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<JobLog> wrapper = req.toQueryWrapper();
        IPage<JobLog> page = page(PageConverter.toMybatis(req, JobLog.class), wrapper);
        return page.convert(jobLogBeanConverter::fromJobLog);
    }

    @Override
    public List<JobLogDTO> list(ListReq req) {
        QueryWrapper<JobLog> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(jobLogBeanConverter::fromJobLog)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(JobLog.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public JobLogClient.GetPreviousContextResp getPreviousContext(String servername, String handler) {
        Zssert.checkStringNotEmpty(servername, "服务不能为空");
        Zssert.checkStringNotEmpty(handler, "Handler不能为空");
        JobLog one = getOne(Wrappers.<JobLog>lambdaQuery()
                .eq(JobLog::getServerName, servername)
                .eq(JobLog::getHandler, handler)
                .orderByDesc(JobLog::getId)
                .last(" limit 1"));
        return Optional.ofNullable(one).map(e -> JobLogClient.GetPreviousContextResp.builder()
                .context(Optional.ofNullable(e.getContext()).orElse(Map.of()))
                .build()).orElse(JobLogClient.GetPreviousContextResp.EMPTY);
    }
}
