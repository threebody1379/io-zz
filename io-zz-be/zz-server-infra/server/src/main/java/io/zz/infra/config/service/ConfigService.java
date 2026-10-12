package io.zz.infra.config.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.config.entity.Config;
import io.zz.infra.config.entity.ConfigValue;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.cloud.vo.ConfigDict;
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
 * 服务配置：配置主体与配置项分开维护，前端分别提交。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface ConfigService {

    IPage<ConfigDTO> page(PageReq pageReq);

    List<ConfigDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    ConfigDict getIfChanged(String servername, Long version);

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
        String servername;
        @CriteriaField(field = "servername", operator = Operator.IN)
        Set<String> servernames;
        // servername 模糊查询：独立属性 + 映射真实列名
        @CriteriaField(field = "servername", operator = Operator.LIKE)
        String servernameLike;
        Config.Type type;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Boolean needValues;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Config, Long>> orderByAsc;

        public QueryWrapper<Config> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Config.class);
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
        Config config;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ConfigDTO config;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ConfigDTO extends Config {
        /**
         * 配置项列表：仅 needValues = true 时组装
         */
        private List<ConfigValue> values;
    }
}
