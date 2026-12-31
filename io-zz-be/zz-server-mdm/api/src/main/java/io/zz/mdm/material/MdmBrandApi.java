package io.zz.mdm.material;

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
 * 品牌主数据对外契约：电商 SPU 只持有 md_brand.id，名称 / 状态一律从本接口读取。
 *
 * <p>调用方看到的品牌 ID 即 md_brand.id。
 */
@HttpExchange("lb://mdm-server/brand")
public interface MdmBrandApi {

    /** 按 ID / 编码批量查询品牌 */
    @PostExchange("/list")
    List<BrandVO> list(@RequestBody ListReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        private Set<Long> ids;
        private String nameLike;
        private EnableEnum status;
        private Integer limitSize;
    }

    @Data
    class BrandVO {
        private Long id;
        private String code;
        private String name;
        private String remark;
        private EnableEnum status;
        private Integer version;
    }
}
