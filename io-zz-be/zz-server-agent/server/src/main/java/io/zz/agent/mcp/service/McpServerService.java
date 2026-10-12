package io.zz.agent.mcp.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.mcp.entity.McpServer;
import io.zz.agent.mcp.entity.McpTool;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

/**
 * MCP 服务器。
 * <p>
 * 请求/返回模型定义在 Service 接口内部，Controller 只定义 HTTP 请求体并通过 toReq() 转换。
 */
public interface McpServerService {

    IPage<McpServerDTO> page(PageReq pageReq);

    List<McpServerDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;
        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        McpServer.Type type;
        McpServer.HealthStatus healthStatus;
        EnableEnum status;

        /**
         * 是否装配工具列表
         */
        @CriteriaField(ignore = true)
        Boolean needTools;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<McpServer, ?>> orderByAsc;

        public QueryWrapper<McpServer> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, McpServer.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;

        @CriteriaField(ignore = true)
        Integer pageSize;

        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        McpServer server;

        /**
         * 工具项：随主表一起提交，无 id 新增、有 id 更新
         */
        List<McpTool> tools;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        McpServerDTO server;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class McpServerDTO extends McpServer {
        /**
         * MCP 工具（needTools = true 时装配）
         */
        List<McpToolService.McpToolDTO> tools;
    }
}
