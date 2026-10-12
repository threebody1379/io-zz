package io.zz.infra.oplog.service;

import io.zz.infra.oplog.entity.Oplog;
import io.zz.support.common.cloud.vo.OplogVO;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface OplogBeanConverter {

    /**
     * 必须禁用 builder 模式，避免 MapStruct + @SuperBuilder 静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    OplogService.OplogDTO fromOplog(Oplog oplog);

    /**
     * 上报 DTO（api 契约）→ 领域实体。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    Oplog fromApiLog(OplogVO opLog);
}
