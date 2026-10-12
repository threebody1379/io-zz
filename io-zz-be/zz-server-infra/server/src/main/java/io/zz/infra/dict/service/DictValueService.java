package io.zz.infra.dict.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.google.common.base.Strings;
import io.zz.infra.dict.dao.DictMapper;
import io.zz.infra.dict.entity.Dict;
import io.zz.infra.dict.entity.DictValue;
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
 * 字典取值：挂在某个字典下，支持树形（parentId）与列表两种形态。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface DictValueService {

    IPage<DictValueDTO> page(PageReq pageReq);

    List<DictValueDTO> list(ListReq listReq);

    /**
     * 树形结构：按 parentId 组装层级，顶级取值 parentId 为 0。
     * 一次查全量后内存构树，不递归查库。
     */
    List<DictValueTreeNodeDTO> tree(TreeReq treeReq);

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
        Long dictId;
        @CriteriaField(field = "dict_id", operator = Operator.IN)
        Set<Long> dictIds;
        @CriteriaField(ignore = true)
        String dictCode;

        Long parentId;
        String code;
        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;
        DictValue.ValueType valueType;
        EnableEnum status;
        @CriteriaField(ignore = true)
        Boolean rootOnly;
        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<DictValue, Long>> orderByAsc;

        public QueryWrapper<DictValue> toQueryWrapper(ApplicationContext applicationContext) {
            QueryWrapper<DictValue> wrapper = QueryWrapperHelper.fromBean(this, DictValue.class);
            if (BooleanUtils.isTrue(rootOnly)) {
                wrapper.lambda().isNull(DictValue::getParentId);
            }
            if (!Strings.isNullOrEmpty(dictCode)) {
                DictMapper dictMapper = applicationContext.getBean(DictMapper.class);
                Set<Long> dictIds = dictMapper.selectList(Wrappers.<Dict>lambdaQuery()
                                .eq(!Strings.isNullOrEmpty(dictCode), Dict::getCode, dictCode))
                        .stream().map(Dict::getId).collect(Collectors.toSet());
                setDictIds(dictIds);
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
        DictValue dictValue;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        DictValueDTO dictValue;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class DictValueDTO extends DictValue {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class DictValueTreeNodeDTO extends DictValue implements TreeUtils.TreeNode<DictValueTreeNodeDTO, Long> {
        /**
         * 子节点：由 {@link TreeUtils#buildTree(List, Object)} 递归绑定
         */
        private List<DictValueTreeNodeDTO> children;
    }
}
