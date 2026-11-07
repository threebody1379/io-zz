package io.zz.ecs.wms.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.wms.entity.StockRecord.StockBizType;
import io.zz.ecs.wms.entity.StockRecord;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 出入库流水查询与记录。
 * <p>
 * 流水为 append-only：不提供 upsert，只通过 {@link #record(RecordReq)} 写入并驱动台账变化。
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface StockRecordService {

    IPage<StockRecordDTO> page(PageReq pageReq);

    List<StockRecordDTO> list(ListReq listReq);

    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 写入一条库存变动流水（append-only）：前后快照由调用方（库存处理器）在 applyQty 后提供。
     * 台账数量变更已在 InventoryService.process 中完成，本方法只落库流水，不二次改台账。
     */
    RecordDTO record(RecordReq recordReq);

    /**
     * 幂等校验：同一 (仓库+SKU) + 业务类型 + 业务单号 是否已存在变动记录。
     */
    boolean existsByBiz(Long warehouseId, Long skuId, StockBizType bizType, String bizNo);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;
        Long warehouseId;
        Long skuId;
        String skuCode;
        // skuName 模糊查询
        @CriteriaField(field = "skuName", operator = Operator.LIKE)
        String skuNameLike;
        // bizType 枚举名等值查询
        StockBizType bizType;
        String direction;
        String relatedOrderNo;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<StockRecord, Long>> orderByAsc;

        public QueryWrapper<StockRecord> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, StockRecord.class);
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
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    /**
     * 流水写入请求：前后快照（available/locked）由库存处理器在 applyQty 后提供。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RecordReq {
        Long warehouseId;
        String warehouseName;
        Long skuId;
        String skuCode;
        String skuName;
        String transNo;
        StockBizType bizType;
        String bizNo;
        String direction;
        BigDecimal changeQty;
        BigDecimal availableBefore;
        BigDecimal availableAfter;
        BigDecimal lockedBefore;
        BigDecimal lockedAfter;
        String summary;
        String remark;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RecordDTO {
        StockRecordDTO stockRecord;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class StockRecordDTO extends StockRecord {
    }
}
