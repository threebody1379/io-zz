package io.zz.sns.im.processor.conversation;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.zz.iam.account.AccountApi;
import io.zz.sns.im.dao.ImConversationMapper;
import io.zz.sns.im.entity.Conversation;
import io.zz.sns.im.service.BeanConverter;
import io.zz.sns.im.service.ImConversationService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
@RequiredArgsConstructor
public class EnsurePrivateConversationProcessor implements ImConversationProcessor {

    private final ImConversationMapper conversationMapper;
    private final AccountApi accountApi;
    private final BeanConverter beanConverter;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.ENSURE_PRIVATE;
    }

    @Override
    public Object process(Object... args) {
        return ensurePrivate((Long) args[0], (WebOperator) args[1]);
    }

    public ImConversationService.ConversationDTO ensurePrivate(Long peerAccountId, WebOperator operator) {
        Zssert.notNull(peerAccountId, ResultCode.INVALID_PARAMS, "对端账号不能为空");
        Zssert.notNull(operator.getOperatorId(), ResultCode.INVALID_PARAMS, "当前账号不能为空");
        Zssert.isTrue(!peerAccountId.equals(operator.getOperatorId()),
                ResultCode.INVALID_PARAMS, "不能与自己发起单聊");
        // AccountApi 经网关透传的 Zz-Account 被 IAM 租户插件过滤，查不到即表示跨租户或账号不存在
        Zssert.checkNotEmpty(
                accountApi.list(AccountApi.ListByIdsReq.builder().ids(Set.of(peerAccountId)).build()),
                ResultCode.ENTITY_NOT_FOUND, "对端账号不存在或不属于当前租户");
        // 双方 ID 归一化后建立唯一单聊会话，避免 A→B 与 B→A 生成两条记录
        long accountA = Math.min(operator.getOperatorId(), peerAccountId);
        long accountB = Math.max(operator.getOperatorId(), peerAccountId);
        Conversation exist = conversationMapper.selectOne(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getType, Conversation.Type.PRIVATE)
                .eq(Conversation::getAccountA, accountA)
                .eq(Conversation::getAccountB, accountB)
                .last("limit 1"));
        if (exist != null) {
            return beanConverter.fromConversation(exist);
        }
        Conversation conversation = Conversation.builder()
                .type(Conversation.Type.PRIVATE)
                .accountA(accountA)
                .accountB(accountB)
                .groupId(0L)
                .lastMessageId(0L)
                .tenantId(operator.getTenantId())
                .creatorId(operator.getOperatorId())
                .creator(operator.getOperatorName())
                .build();
        conversationMapper.insert(conversation);
        return beanConverter.fromConversation(conversationMapper.selectById(conversation.getId()));
    }
}
