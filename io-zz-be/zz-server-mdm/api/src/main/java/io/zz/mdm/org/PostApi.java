package io.zz.mdm.org;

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
 * 岗位主数据对外契约：供 iam 等服务按岗位编码批量回显岗位名称。
 */
@HttpExchange("lb://mdm-server/post")
public interface PostApi {

    /**
     * 按岗位编码批量查询（仅返回调用方关心的字段）
     */
    @PostExchange("/list")
    List<PostVO> list(@RequestBody ListReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        /** 岗位编码集合；为空时不按编码过滤 */
        private Set<String> codes;
        /** 返回条数上限，默认 200 */
        private Integer limitSize;
    }

    @Data
    class PostVO {
        private Long id;
        private String code;
        private String name;
        private Long categoryId;
        private Integer priority;
        private EnableEnum status;
    }
}
