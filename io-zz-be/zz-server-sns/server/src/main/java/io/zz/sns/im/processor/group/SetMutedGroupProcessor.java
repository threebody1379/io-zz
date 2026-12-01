package io.zz.sns.im.processor.group;

import io.zz.sns.im.dao.ImGroupMapper;
import io.zz.sns.im.entity.Group;
import io.zz.sns.im.service.ImGroupService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class SetMutedGroupProcessor implements ImGroupProcessor {

    private final ImGroupMapper groupMapper;
    private final ImGroupSupport support;

    @Override
    public ImGroupAction action() {
        return ImGroupAction.SET_MUTED;
    }

    @Override
    public Object process(Object... args) {
        setMuted((ImGroupService.SetMutedReq) args[0]);
        return null;
    }

    public void setMuted(ImGroupService.SetMutedReq req) {
        Zssert.notNull(req, ResultCode.INVALID_PARAMS, "禁言请求不能为空");
        Zssert.notNull(req.getGroupId(), ResultCode.INVALID_PARAMS, "群ID不能为空");
        Zssert.notNull(req.getMuted(), ResultCode.INVALID_PARAMS, "禁言状态不能为空");
        Group group = support.one(req.getGroupId());
        WebOperator operator = support.operator(req.getOperator());
        support.requireOwner(group, operator);
        if (Boolean.TRUE.equals(req.getMuted()) == Boolean.TRUE.equals(group.getMuted())) {
            return;
        }
        group.setMuted(req.getMuted());
        support.bumpVersion(group, operator);
        groupMapper.updateById(group);
        support.sendGroupUpserted(groupMapper.selectById(req.getGroupId()));
        support.sendNotice(req.getGroupId(), req.getMuted() ? "群主开启了全员禁言" : "群主关闭了全员禁言",
                operator, List.of());
    }
}
