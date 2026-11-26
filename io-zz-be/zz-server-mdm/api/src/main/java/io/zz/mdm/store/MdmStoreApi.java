package io.zz.mdm.store;

import io.zz.support.common.enums.EnableEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Set;

/**
 * 店铺主数据对外契约：ECS 的订单 / 支付只持有 md_store.id，门店编码与名称统一从本接口读取。
 *
 * <p>调用方看到的门店 ID 即 md_store.id；线下门店按 storeType=OFFLINE 过滤。
 */
@HttpExchange("lb://mdm-server/store")
public interface MdmStoreApi {

    /** 按 ID / 编码批量查询店铺 */
    @PostExchange("/list")
    List<StoreVO> list(@RequestBody ListReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        private Set<Long> ids;
        private String code;
        private EnableEnum status;
        /** OFFLINE / ONLINE / VIRTUAL（契约层不依赖 mdm-server 的枚举） */
        private String storeType;
        private Integer limitSize;
    }

    @Data
    class StoreVO {
        private Long id;
        private String code;
        private String name;
        private String storeType;
        private EnableEnum status;
    }
}
