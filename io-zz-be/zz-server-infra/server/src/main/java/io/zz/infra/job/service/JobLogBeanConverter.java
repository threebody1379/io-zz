package io.zz.infra.job.service;

import io.zz.infra.job.entity.JobLog;
import io.zz.support.common.cloud.vo.JobLogVO;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface JobLogBeanConverter {

    /**
     * 必须禁用 builder 模式，避免 MapStruct + @SuperBuilder 静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    JobLogService.JobLogDTO fromJobLog(JobLog jobLog);

    /**
     * 上报 DTO（api 契约）→ 领域实体。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    JobLog fromApiLog(JobLogVO jobLogVO);
}
