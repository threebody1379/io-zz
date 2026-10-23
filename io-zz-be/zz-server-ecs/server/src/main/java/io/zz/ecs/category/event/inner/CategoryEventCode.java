package io.zz.ecs.category.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum CategoryEventCode implements IEventCode {
    CATEGORY_UPSERTED("category-upserted", "商品分类变更"),
    ;

    private final String eventName;
    private final String desc;
}
