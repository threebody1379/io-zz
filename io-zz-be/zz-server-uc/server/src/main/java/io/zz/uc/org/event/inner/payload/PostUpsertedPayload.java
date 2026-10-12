package io.zz.uc.org.event.inner.payload;

import io.zz.uc.org.service.PostService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 岗位变更事件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PostUpsertedPayload implements Serializable {
    private PostService.PostDTO newValue;
    private PostService.PostDTO oldValue;
}
