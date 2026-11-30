package io.zz.sns.im.event.inner.payload;

import io.zz.sns.im.service.ImGroupService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImGroupUpsertedPayload implements Serializable {
    private ImGroupService.GroupDTO newValue;
    /** 群成员变更事件携带本次新增成员；群主档变更时为空 */
    private List<Long> memberIds;
}
