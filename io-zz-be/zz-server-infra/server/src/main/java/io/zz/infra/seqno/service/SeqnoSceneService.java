package io.zz.infra.seqno.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.seqno.SeqnoApi;
import io.zz.infra.seqno.entity.SeqnoLog;
import io.zz.infra.seqno.entity.SeqnoScene;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 发号器场景定义维护与原子发号。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface SeqnoSceneService {

    IPage<SeqnoSceneDTO> page(PageReq pageReq);

    List<SeqnoSceneDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 原子发号：按场景规则生成下一个编码并写入流水，返回结果（场景不存在/未启用抛异常）。
     * callerServername 为 Zz-Servername 标识的调用方服务名，按场景归属服务白名单校验。
     */
    SeqnoApi.GenerateResp generate(SeqnoApi.GenerateReq req, WebOperator operator, String callerServername);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;
        // 归属服务：owner 是 JSON 数组，按「包含该服务」过滤，不走默认 EQ
        @CriteriaField(ignore = true)
        String owner;
        String name;
        // 模糊查 name：独立属性 + 映射真实列名
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        EnableEnum status;
        SeqnoScene.ResetType resetType;

        // 是否回填示例编码（基于当前 current_value 预览）
        @CriteriaField(ignore = true)
        Boolean needSample;

        // 是否附带返回该场景的流水（seqno_log），管理端查看用，不落库
        @CriteriaField(ignore = true)
        Boolean needLogs;

        // 模板变量：供示例编码预览渲染 ${param:key}，不参与 SQL
        @CriteriaField(ignore = true)
        Map<String, Object> params;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<SeqnoScene, Long>> orderByAsc;

        public QueryWrapper<SeqnoScene> toQueryWrapper() {
            QueryWrapper<SeqnoScene> wrapper = QueryWrapperHelper.fromBean(this, SeqnoScene.class);
            if (owner != null && !owner.isBlank()) {
                // owner 是 JSON 数组，第二个参数须是合法 JSON 字符串值（带双引号）
                wrapper.apply("JSON_CONTAINS(owner, {0})", JsonUtil.toJsonString(owner));
            }
            return wrapper;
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
        SeqnoScene scene;
        String sceneDesc;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        SeqnoSceneDTO scene;
    }

    @Data
    @SuperBuilder(toBuilder = true)
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SeqnoSceneDTO extends SeqnoScene {
        /**
         * 示例编码（基于当前 current_value 预览，不落库）
         */
        private String sample;

        /**
         * 该场景的流水（needLogs=true 时回填，管理端查看用，不落库）
         */
        private List<SeqnoLog> logs;
    }
}
