package io.zz.sns.im.processor.group;

import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImGroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class ListGroupProcessor implements ImGroupProcessor {

    private final ImGroupMapper groupMapper;
    private final BeanConverter beanConverter;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.LIST;
    }

    @Override
    public Object process(Object... args) {
        return list((ImGroupService.ListReq) args[0]);
    }

    public List<ImGroupService.GroupDTO> list(ImGroupService.ListReq req) {
        return groupMapper.selectList(req.toQueryWrapper()
                        .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromGroup).toList();
    }
}
