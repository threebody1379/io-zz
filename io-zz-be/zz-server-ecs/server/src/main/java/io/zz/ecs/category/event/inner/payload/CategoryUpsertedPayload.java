package io.zz.ecs.category.event.inner.payload;

import io.zz.ecs.category.service.CategoryService;
import lombok.*;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CategoryUpsertedPayload implements Serializable {
    private CategoryService.CategoryDTO newValue;
    private CategoryService.CategoryDTO oldValue;
}
