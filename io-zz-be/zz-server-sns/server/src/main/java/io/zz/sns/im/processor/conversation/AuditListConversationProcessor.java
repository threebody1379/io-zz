package io.zz.sns.im.processor.conversation;

import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** 审计会话列表：查询当前租户全部会话，不按当前账号过滤已退群会话，也不装配未读数 */
@Component
@RequiredArgsConstructor
public class AuditListConversationProcessor implements ImConversationProcessor {

    private final ImConversationMapper conversationMapper;
    private final BeanConverter beanConverter;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.AUDIT_LIST;
    }

    @Override
    public Object process(Object... args) {
        return list((ImConversationService.ListReq) args[0]);
    }

    public List<ImConversationService.ConversationDTO> list(ImConversationService.ListReq req) {
        return conversationMapper.selectList(req.toQueryWrapper()
                        .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200)))
                .stream().map(beanConverter::fromConversation).toList();
    }
}
