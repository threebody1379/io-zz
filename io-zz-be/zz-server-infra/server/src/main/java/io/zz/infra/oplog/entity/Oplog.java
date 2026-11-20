package io.zz.infra.oplog.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 操作日志：各服务通过 {@code OplogApi#sendBatch} 批量上报的接口调用/业务操作日志。
 * <p>
 * 只增不改（无业务修改入口），因此继承 {@link InsertTenantEntity} 而非 UpsertEntity，不落 modifier 等列。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "oplog", autoResultMap = true)
public class Oplog extends InsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 来源服务名（如 iam / infra）
     */
    private String serverName;

    /**
     * 链路 traceId
     */
    private String traceId;

    /**
     * 操作名称（接口名/业务动作）
     */
    private String name;

    /**
     * 处理类 / handler 标识
     */
    private String handler;

    /**
     * 请求路径
     */
    private String url;

    /**
     * 客户端 IP
     */
    private String ip;

    /**
     * 请求内容（JSON 字符串）
     */
    private String req;

    /**
     * 响应内容（JSON 字符串）
     */
    private String resp;

    /**
     * 操作发生时间
     */
    private LocalDateTime opTime;

    /**
     * 耗时（毫秒）
     */
    private Long timeCost;
}
