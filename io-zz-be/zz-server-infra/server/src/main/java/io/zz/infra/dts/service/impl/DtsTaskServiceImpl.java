package io.zz.infra.dts.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.dts.dao.DtsTaskMapper;
import io.zz.infra.dts.entity.DtsTask;
import io.zz.infra.dts.event.inner.DtsTaskEventCode;
import io.zz.infra.dts.event.inner.payload.DtsTaskUpsertedPayload;
import io.zz.infra.dts.service.DtsTaskBeanConverter;
import io.zz.infra.dts.service.DtsTaskService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 上传下载中心任务：跨服务 upsert 写入 + 管理端查询。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DtsTaskServiceImpl extends ServiceImpl<DtsTaskMapper, DtsTask> implements DtsTaskService {

    private final DtsTaskBeanConverter dtsTaskBeanConverter;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        DtsTask dtsTask = req.getDtsTask();
        Zssert.checkNonNull(dtsTask, "任务不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        DtsTaskDTO exist = Optional.ofNullable(dtsTask.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (dtsTask.getId() == null) {
            if (dtsTask.getStatus() == null) {
                dtsTask.setStatus(DtsTask.Status.PENDING);
            }
            dtsTask.setCreator(req.getOperator().getOperatorName());
            dtsTask.setCreatorId(req.getOperator().getOperatorId());
            dtsTask.setModifier(req.getOperator().getOperatorName());
            dtsTask.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(dtsTask);
        } else {
            // 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(dtsTask, "id");
            dtsTask.setModifier(req.getOperator().getOperatorName());
            dtsTask.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(dtsTask);
        }

        DtsTaskDTO upserted = list(ListReq.builder().id(dtsTask.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(DtsTaskEventCode.DTS_TASK_UPSERTED,
                    DtsTaskUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .dtsTask(upserted)
                .build();
    }

    @Override
    public IPage<DtsTaskDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<DtsTask> wrapper = req.toQueryWrapper();
        IPage<DtsTask> page = page(PageConverter.toMybatis(req, DtsTask.class), wrapper);
        return page.convert(dtsTaskBeanConverter::fromDtsTask);
    }

    @Override
    public List<DtsTaskDTO> list(ListReq req) {
        QueryWrapper<DtsTask> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(dtsTaskBeanConverter::fromDtsTask)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(DtsTask.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
