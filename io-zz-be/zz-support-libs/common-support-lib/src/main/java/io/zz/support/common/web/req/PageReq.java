package io.zz.support.common.web.req;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 如果作为接口调用的参数使用。建议使用。支持builder 模式构建参数，对参数构造更友好。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PageReq implements IPageReq {
    Integer page;
    Integer pageSize;
    List<String> sort;
}
