package io.zz.sns.external.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.external.dao.AnalysisSnapshotMapper;
import io.zz.sns.external.entity.AnalysisSnapshot;
import io.zz.sns.external.service.AnalysisService;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalysisServiceImpl extends ServiceImpl<AnalysisSnapshotMapper, AnalysisSnapshot>
        implements AnalysisService {

    private final BeanConverter beanConverter;

    @Override
    public IPage<AnalysisSnapshotDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("statDate__DESC", "collectTime__DESC"));
        }
        return page(PageConverter.toMybatis(req, AnalysisSnapshot.class), req.toQueryWrapper())
                .convert(beanConverter::fromAnalysisSnapshot);
    }

    @Override
    public List<AnalysisSnapshotDTO> list(ListReq req) {
        return query(req).stream().map(beanConverter::fromAnalysisSnapshot).toList();
    }

    @Override
    public List<AnalysisSnapshotDTO> latest(ListReq req) {
        ListReq latestReq = req == null ? new ListReq() : req;
        latestReq.setLimitSize(Optional.ofNullable(latestReq.getLimitSize()).orElse(500));
        latestReq.setOrderByDesc(List.of(AnalysisSnapshot::getStatDate, AnalysisSnapshot::getCollectTime));
        // 同一 metricType 可能多次采集，按日期 + 采集时间倒序后保留首条
        Map<AnalysisSnapshot.MetricType, AnalysisSnapshotDTO> latestByType = new LinkedHashMap<>();
        for (AnalysisSnapshotDTO dto : list(latestReq)) {
            latestByType.putIfAbsent(dto.getMetricType(), dto);
        }
        return new ArrayList<>(latestByType.values());
    }

    @Override
    public int insertSnapshots(List<AnalysisSnapshot> snapshots, WebOperator operator) {
        if (CollectionUtils.isEmpty(snapshots)) {
            return 0;
        }
        Zssert.checkNonNull(operator, ResultCode.INVALID_PARAMS, "操作人不能为空");
        // 未登录的内部调用按系统操作人归档，避免 creator 非空约束失败
        WebOperator creator = StringUtils.isBlank(operator.getOperatorName())
                ? WebOperator.SYS : operator;
        snapshots.forEach(snapshot -> {
            Zssert.checkNonNull(snapshot.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
            Zssert.checkNonNull(snapshot.getMetricType(), ResultCode.INVALID_PARAMS, "指标类型不能为空");
            Zssert.checkNonNull(snapshot.getStatDate(), ResultCode.INVALID_PARAMS, "统计日期不能为空");
            snapshot.setCreator(creator.getOperatorName());
            snapshot.setCreatorId(creator.getOperatorId());
        });
        return saveBatch(snapshots) ? snapshots.size() : 0;
    }

    private List<AnalysisSnapshot> query(ListReq req) {
        QueryWrapper<AnalysisSnapshot> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByDesc())) {
            req.getOrderByDesc().forEach(column -> wrapper.lambda().orderByDesc(column));
        }
        return list(wrapper);
    }
}
