package io.zz.mdm.region.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.region.domain.Region;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.utils.TreeUtils;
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
 * 行政区划（国家/省/市/县/乡镇）查询与维护。
 * 按租户隔离（md_region.tenant_id），租户可在自己的区划树下自行添加镇/街道；
 * 变更不发领域事件，层级与状态由管理端显式维护。主键 IdType.AUTO，code 为租户内业务身份。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface RegionService {

    IPage<RegionDTO> page(PageReq pageReq);

    List<RegionDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    List<RegionTreeNodeDTO> tree(TreeReq treeReq);

    UpsertDTO upsert(UpsertReq upsertReq);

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
        // name 模糊查询：前端按名称搜省市区
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        Long parentId;
        Short level;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<Region, Long>> orderByAsc;

        public QueryWrapper<Region> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, Region.class);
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
    class TreeReq extends ListReq {
        /**
         * 根节点父ID（如 0 查顶层；null 时由 TreeUtils 自动识别根节点；指定具体 id 取该节点子树）
         */
        @CriteriaField(ignore = true)
        Long rootId;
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
        Region region;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        RegionDTO region;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class RegionDTO extends Region {
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class RegionTreeNodeDTO extends Region implements TreeUtils.TreeNode<RegionTreeNodeDTO, Long> {
        private List<RegionTreeNodeDTO> children;
    }
}
