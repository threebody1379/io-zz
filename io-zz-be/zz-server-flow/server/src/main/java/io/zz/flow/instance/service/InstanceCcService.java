package io.zz.flow.instance.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.flow.instance.entity.Instance;
import io.zz.flow.instance.entity.InstanceCc;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程抄送记录服务：查询抄送给我的申请单。
 * <p>
 * 抄送记录由运行时同步生成（流程流经抄送节点后按节点配置的抄送人落库），本服务负责查询与统一写入：
 * 「抄送我的」传 {@code ccPersonId} = 当前登录人员ID，列表按抄送时间倒序；
 * 写入只有 {@link #upsert}，按 (instanceId, nodeId, ccPersonId) 幂等，并在真正写库后发变更事件。
 * 请求/返回模型一律定义在接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface InstanceCcService {

    /**
     * 抄送记录统一写入口（内部编排）：已存在 / 并发插入被唯一键拦下时不写库也不发事件。
     */
    UpsertDTO upsert(UpsertReq req);

    IPage<InstanceCcDTO> page(PageReq pageReq);

    List<InstanceCcDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        /** 流程实例ID */
        Long instanceId;
        /** 抄送人ID（「抄送我的」传当前登录人员ID） */
        Long ccPersonId;

        // 实例侧筛选条件：不在本表，由 ServiceImpl 先查实例ID集合再 IN 过滤
        /** 申请标题（模糊匹配，按所属申请单过滤） */
        @CriteriaField(ignore = true)
        String titleLike;
        /** 申请单状态（按所属申请单过滤） */
        @CriteriaField(ignore = true)
        Instance.Status status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        /** 是否装配申请单摘要（列表展示申请信息时传 true） */
        @CriteriaField(ignore = true)
        Boolean needInstance;
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<InstanceCc, Long>> orderByAsc;

        public QueryWrapper<InstanceCc> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, InstanceCc.class);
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

    /** 抄送记录写入请求：只新增不修改，无需 patch / 局部更新 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        InstanceCc cc;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        InstanceCcDTO cc;
        boolean changed;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class InstanceCcDTO extends InstanceCc {

        /**
         * 所属申请单摘要（needInstance=true 时装配，供列表展示标题 / 流程 / 发起人 / 状态）
         */
        private InstanceService.InstanceDTO instance;

        public Set<InstanceCc.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(InstanceCc.Feature.values(), getFeature());
        }
    }
}
