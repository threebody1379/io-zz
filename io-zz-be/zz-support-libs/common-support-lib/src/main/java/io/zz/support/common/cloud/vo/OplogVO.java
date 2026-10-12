package io.zz.support.common.cloud.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public
class OplogVO {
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

    /**
     * 租户
     */
    private Long tenantId;

    /**
     * 操作人
     */
    private Long operatorId;

    /**
     * 操作时间
     */
    private String operatorName;
}
