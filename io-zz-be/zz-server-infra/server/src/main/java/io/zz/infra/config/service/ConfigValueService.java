package io.zz.infra.config.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.google.common.base.Strings;
import io.zz.infra.config.dao.ConfigMapper;
import io.zz.infra.config.entity.Config;
import io.zz.infra.config.entity.ConfigValue;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.context.ApplicationContext;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 配置项：挂在某个配置下，支持树形（parentId）与列表两种形态。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface ConfigValueService {

    IPage<ConfigValueDTO> page(PageReq pageReq);

    List<ConfigValueDTO> list(ListReq listReq);

    /**
     * 树形结构：按 parentId 组装层级，顶级取值 parentId 为 0。
     * 一次查全量后内存构树，不递归查库。
     */
    List<ConfigValueTreeNodeDTO> tree(TreeReq treeReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        Long configId;
        @CriteriaField(field = "config_id", operator = Operator.IN)
        Set<Long> configIds;
        String servername;

        Long parentId;
        String code;
        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;
        ConfigValue.ValueType valueType;
        EnableEnum status;
        @CriteriaField(ignore = true)
        Boolean rootOnly;
        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<ConfigValue, Long>> orderByAsc;

        public QueryWrapper<ConfigValue> toQueryWrapper(ApplicationContext applicationContext) {
            QueryWrapper<ConfigValue> wrapper = QueryWrapperHelper.fromBean(this, ConfigValue.class);
            if (BooleanUtils.isTrue(rootOnly)) {
                wrapper.lambda().isNull(ConfigValue::getParentId);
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
     * 树形查询：复用 ListReq 的过滤条件，额外指定从哪个父节点开始构树。
     */
    @Data
    class TreeReq extends ListReq {
        /**
         * 根节点的父 id：不传时默认 0（从顶级取值开始）
         */
        @CriteriaField(ignore = true)
        Long rootId;


    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        ConfigValue configValue;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ConfigValueDTO configValue;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ConfigValueDTO extends ConfigValue {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ConfigValueTreeNodeDTO extends ConfigValue implements TreeUtils.TreeNode<ConfigValueTreeNodeDTO, Long> {
        /**
         * 子节点：由 {@link TreeUtils#buildTree(List, Object)} 递归绑定
         */
        private List<ConfigValueTreeNodeDTO> children;
    }
}
