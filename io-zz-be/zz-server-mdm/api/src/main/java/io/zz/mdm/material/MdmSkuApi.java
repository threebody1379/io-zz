package io.zz.mdm.material;

import io.zz.support.common.enums.EnableEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * SKU 主数据对外契约：ECS 销售层只绑定 md_sku.id，编码 / 名称 / 规格 / 静态履约能力从本接口读取。
 *
 * <p>MDM 的 price 是静态参考价，不作为成交价；销售价由 ECS 的 goods_spu_sku 单独维护。
 */
@HttpExchange("lb://mdm-server/sku")
public interface MdmSkuApi {

    /** 按 ID / 编码批量查询 SKU（detail 也走本接口，传入 ids 即可） */
    @PostExchange("/list")
    List<SkuVO> list(@RequestBody ListReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        private Set<Long> ids;
        private String code;
        private String codeLike;
        private String nameLike;
        private Long materialId;
        private Long categoryId;
        private Long brandId;
        private String keyword;
        private EnableEnum status;
        private Integer limitSize;
    }

    @Data
    class SkuVO {
        private Long id;
        private String code;
        private String name;
        private Long materialId;
        /** md_material.material_type 的枚举名（RAW/WIP/FG/PACK/CONSUMABLE/VIRTUAL） */
        private String materialType;
        private Long categoryId;
        private Long brandId;
        /** 静态参考价，非成交价 */
        private BigDecimal price;
        private String image;
        private String spec;
        private String barcode;
        /** DeliveryType 枚举名列表 */
        private List<String> deliveryMethods;
        /** 虚拟交付物业务编码 */
        private String deliverCode;
        private EnableEnum status;
        private Integer version;
    }
}
