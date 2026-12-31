package io.zz.sns.im.processor.group;

import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.service.ImGroupService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
@RequiredArgsConstructor
public class UpsertGroupProcessor implements ImGroupProcessor {

    private final ImGroupMapper groupMapper;
    private final ImGroupSupport support;
    private final ImConversationService conversationService;
    private final AddMembersGroupProcessor addMembersProcessor;
    private final BeanConverter beanConverter;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.UPSERT;
    }

    @Override
    public Object process(Object... args) {
        return upsert((ImGroupService.UpsertReq) args[0]);
    }

    public ImGroupService.GroupDTO upsert(ImGroupService.UpsertReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "群请求不能为空");
        Group group = req.getGroup();
        Zssert.notNull(group, ResultCode.INVALID_PARAMS, "群不能为空");
        Zssert.checkStringNotEmpty(group.getName(), ResultCode.INVALID_PARAMS, "群名称不能为空");
        WebOperator operator = support.operator(req.getOperator());

        boolean inserted = group.getId() == null;
        if (inserted) {
            group.setOwnerId(operator.getOperatorId());
            group.setStatus(Group.Status.ENABLE);
            group.setMuted(false);
            group.setVersion(0);
            group.setTenantId(operator.getTenantId());
            group.setCreatorId(operator.getOperatorId());
            group.setCreator(operator.getOperatorName());
            groupMapper.insert(group);
        } else {
            support.one(group.getId());
            group.setModifierId(operator.getOperatorId());
            group.setModifier(operator.getOperatorName());
            MybatisPlusHelper.nonNullContent(group, "id");
            groupMapper.updateById(group);
        }

        Group stored = groupMapper.selectById(group.getId());
        ImGroupService.GroupDTO dto = beanConverter.fromGroup(stored);
        support.sendGroupUpserted(stored);
        if (inserted) {
            addMembersProcessor.addMembers(ImGroupService.AddMembersReq.builder()
                    .groupId(group.getId())
                    .accountIds(Set.of(operator.getOperatorId()))
                    .operator(operator)
                    .build());
            conversationService.ensureGroup(group.getId(), operator);
        }
        return dto;
    }
}
