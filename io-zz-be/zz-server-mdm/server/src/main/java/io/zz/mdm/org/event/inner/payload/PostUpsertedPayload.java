package io.zz.mdm.org.event.inner.payload;

import io.zz.mdm.org.service.PostService;
import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 岗位变更事件载荷。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PostUpsertedPayload implements Serializable {
    private PostService.PostDTO newValue;
    private PostService.PostDTO oldValue;
    private WebOperator operator;
}
