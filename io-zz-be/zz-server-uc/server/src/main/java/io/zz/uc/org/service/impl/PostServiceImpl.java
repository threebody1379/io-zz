package io.zz.uc.org.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.uc.org.dao.PostMapper;
import io.zz.uc.org.entity.Post;
import io.zz.uc.org.event.inner.OrgEventCode;
import io.zz.uc.org.event.inner.payload.PostUpsertedPayload;
import io.zz.uc.org.service.OrgBeanConverter;
import io.zz.uc.org.service.PostService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PostServiceImpl extends ServiceImpl<PostMapper, Post> implements PostService {

    private final EventProducer eventProducer;
    private final OrgBeanConverter orgBeanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Post post = req.getPost();
        Zssert.checkNonNull(post, "岗位不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(post.getName(), "岗位名称不能为空");

        PostDTO exist = Optional.ofNullable(post.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (post.getId() == null) {
            if (post.getCode() != null) {
                Zssert.check(count(Wrappers.<Post>lambdaQuery().eq(Post::getCode, post.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "岗位编码[{}]已存在", post.getCode());
            }
            post.setCreator(req.getOperator().getOperatorName());
            post.setCreatorId(req.getOperator().getOperatorId());
            post.setModifier(req.getOperator().getOperatorName());
            post.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(post);
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(post, "id");
            post.setModifier(req.getOperator().getOperatorName());
            post.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(post);
        }

        PostDTO upserted = list(ListReq.builder().id(post.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OrgEventCode.POST_UPSERTED,
                    PostUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .post(upserted)
                .build();
    }

    @Override
    public IPage<PostDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Post> wrapper = req.toQueryWrapper();
        IPage<Post> page = page(PageConverter.toMybatis(req, Post.class), wrapper);
        return page.convert(orgBeanConverter::fromPost);
    }

    @Override
    public List<PostDTO> list(ListReq req) {
        QueryWrapper<Post> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(orgBeanConverter::fromPost)
                .collect(Collectors.toList());
    }
}
