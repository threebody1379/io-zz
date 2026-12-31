package io.zz.mdm.org.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.foundation.dao.CategoryMapper;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.foundation.entity.Category.CategoryType;
import io.zz.mdm.org.dao.PostMapper;
import io.zz.mdm.org.domain.Post;
import io.zz.mdm.org.event.inner.OrgEventCode;
import io.zz.mdm.org.event.inner.payload.PostUpsertedPayload;
import io.zz.mdm.org.service.BeanConverter;
import io.zz.mdm.org.service.PostService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PostServiceImpl extends ServiceImpl<PostMapper, Post> implements PostService {

    private static final Set<String> NULLABLE_FIELDS = Set.of("categoryId");

    private final CategoryMapper categoryMapper;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Post post = req.getPost();
        Zssert.checkNonNull(post, "岗位不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(post.getName(), "岗位名称不能为空");

        PostDTO exist = Optional.ofNullable(post.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean clearingCategory = req.getUpdateNullFields() != null
                && req.getUpdateNullFields().contains("categoryId");
        Long effectiveCategoryId = clearingCategory ? null : Optional.ofNullable(post.getCategoryId())
                .orElseGet(() -> Optional.ofNullable(exist).map(Post::getCategoryId).orElse(null));
        if (effectiveCategoryId != null) {
            Category category = categoryMapper.selectById(effectiveCategoryId);
            Zssert.checkNonNull(category, ResultCode.INVALID_PARAMS, "岗位分类不存在");
            Zssert.check(category.getType() == CategoryType.POST,
                    ResultCode.INVALID_PARAMS, "岗位分类不存在");
            Zssert.check(category.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "岗位分类[{}]已禁用", category.getName());
        }

        boolean isChanged;
        if (exist == null) {
            Zssert.check(StringUtils.isNotBlank(post.getCode()), ResultCode.INVALID_PARAMS, "岗位编码不能为空");
            Zssert.check(count(Wrappers.<Post>lambdaQuery().eq(Post::getCode, post.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "岗位编码[{}]已存在", post.getCode());
            if (post.getStatus() == null) {
                post.setStatus(EnableEnum.ENABLE);
            }
            post.setCreator(req.getOperator().getOperatorName());
            post.setCreatorId(req.getOperator().getOperatorId());
            post.setModifier(req.getOperator().getOperatorName());
            post.setModifierId(req.getOperator().getOperatorId());
            save(post);
            isChanged = true;
        } else {
            post.setCode(exist.getCode());
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(post, "id");
            post.setModifier(req.getOperator().getOperatorName());
            post.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(post);
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<Post> nullUpdater = Wrappers.<Post>update().eq("id", post.getId());
                for (String field : req.getUpdateNullFields()) {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Post.class, field), null);
                }
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        PostDTO upserted = list(ListReq.builder().id(post.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OrgEventCode.POST_UPSERTED,
                    PostUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .build());
        }
        return UpsertDTO.builder().post(upserted).build();
    }

    @Override
    public IPage<PostDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Post> wrapper = req.toQueryWrapper();
        IPage<PostDTO> converted = page(PageConverter.toMybatis(req, Post.class), wrapper)
                .convert(beanConverter::fromPost);
        assemble(converted.getRecords(), req);
        return converted;
    }

    @Override
    public List<PostDTO> list(ListReq req) {
        QueryWrapper<Post> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(field -> wrapper.lambda().orderByAsc(field));
        }
        List<PostDTO> records = list(wrapper).stream()
                .map(beanConverter::fromPost)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    private void assemble(List<PostDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !BooleanUtils.isTrue(req.getNeedCategory())) {
            return;
        }
        Set<Long> categoryIds = records.stream().map(Post::getCategoryId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (categoryIds.isEmpty()) {
            return;
        }
        Map<Long, Category> categoryMap = categoryMapper.selectList(Wrappers.<Category>lambdaQuery()
                        .in(Category::getId, categoryIds)
                        .last("limit 10000")).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        records.forEach(e -> e.setCategory(categoryMap.get(e.getCategoryId())));
    }
}
