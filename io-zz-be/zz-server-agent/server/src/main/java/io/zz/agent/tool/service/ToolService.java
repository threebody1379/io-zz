package io.zz.agent.tool.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.tool.entity.Tool;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.springframework.ai.tool.ToolCallback;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户自定义工具（目前仅 HTTP）。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface ToolService {

    IPage<ToolDTO> page(PageReq pageReq);

    List<ToolDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 按多个 id 批量构造运行期 {@link ToolCallback}（供 Agent 编排时挂载），结果顺序与入参 ids 一致。
     * 结果按 id 缓存在 {@code ToolServiceImpl} 的 LoadingCache 中，避免每次回表重建；
     * 工具变更（upsert）后会主动失效对应缓存。目前仅实现 HTTP 类型，
     * 其它类型在 {@code ToolServiceImpl#buildToolCallback} 的扩展点补充。
     */
    List<ToolCallback> getTools(Set<Long> ids);

    /**
     * 测试用：按 id 取出运行期 {@link ToolCallback} 并调用一次，返回原始结果字符串。
     */
    CallDTO call(CallReq callReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        Tool.Type type;

        EnableEnum status;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Tool, ?>> orderByAsc;

        public QueryWrapper<Tool> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Tool.class);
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

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Tool tool;
        String scene;
        WebOperator operator;
    }

    /**
     * 测试调用请求：按工具 id + 入参触发一次 call。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CallReq {
        Long id;
        Map<String, Object> params;
    }

    /**
     * 测试调用返回：回显 id 与 call 的原始结果。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CallDTO {
        Long id;
        String result;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ToolDTO tool;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ToolDTO extends Tool {
    }
}
