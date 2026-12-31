package io.zz.ecs.tms.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.tms.entity.LogisticsSupplier;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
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
 * 物流供应商档案的查询与维护。以 id 为标识、type 为路由键，展示与检索统一用 type + description。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface LogisticsSupplierService {

    IPage<LogisticsSupplierDTO> page(PageReq pageReq);

    List<LogisticsSupplierDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 已接入 {@code LogisticsProvider} 适配器的承运商类型，供前端下拉选项区分「可对接 / 仅手工维护」。
     */
    Set<LogisticsSupplier.Type> supportedProviderTypes();

    /**
     * 当前租户下可用于自动履约的承运商类型（按 priority、id 升序去重）：
     * 仅保留启用且适配器已装配的档案，供下单页下拉选项与默认承运商解析共用。
     */
    List<LogisticsSupplier.Type> enabledTypes();

    /**
     * 下单 / 预结算未指定承运商时的默认类型：取 {@link #enabledTypes()} 首项，
     * 无可用档案时回落 SF，由履约侧给出明确报错。
     * <p>
     * 避免把缺省承运商硬编码为 SF：本地 / 联调环境通常只启用 MOCK，硬编码会让所有快递订单
     * 在支付后履约建单时因「未配置启用的物流供应商」卡住。
     */
    LogisticsSupplier.Type defaultType();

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

        // 说明模糊查询：属性名 ≠ 列名，显式映射真实列
        @CriteriaField(field = "description", operator = Operator.LIKE)
        String descriptionLike;
        // 承运商类型等值
        LogisticsSupplier.Type type;
        EnableEnum status;
        Long orgId;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<LogisticsSupplier, Long>> orderByAsc;

        public QueryWrapper<LogisticsSupplier> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, LogisticsSupplier.class);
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
        LogisticsSupplier supplier;
        /**
         * 需要显式置空的字段（Java 属性名）。updateById 默认忽略 null 字段，
         * 前端把字段更新为空时通过该属性声明。
         */
        List<String> updateNullFields;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        LogisticsSupplierDTO supplier;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class LogisticsSupplierDTO extends LogisticsSupplier {
    }
}
