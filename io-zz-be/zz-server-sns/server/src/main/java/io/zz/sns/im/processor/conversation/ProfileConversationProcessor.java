package io.zz.sns.im.processor.conversation;

import io.zz.iam.account.AccountApi;
import io.zz.sns.im.service.ImConversationService;
import io.zz.sns.im.ws.ImSessionRegistry;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
@RequiredArgsConstructor
public class ProfileConversationProcessor implements ImConversationProcessor {

    private final AccountApi accountApi;
    private final ImSessionRegistry sessionRegistry;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.PROFILE;
    }

    @Override
    public Object process(Object... args) {
        return profile((Long) args[0], (WebOperator) args[1]);
    }

    public ImConversationService.AccountProfileDTO profile(Long accountId, WebOperator operator) {
        Zssert.notNull(accountId, ResultCode.INVALID_PARAMS, "账号不能为空");
        // AccountApi.list 经网关透传租户上下文，查不到即表示跨租户或账号不存在
        AccountApi.AccountVO account = accountApi.list(
                        AccountApi.ListByIdsReq.builder().ids(Set.of(accountId)).build())
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("账号不存在或不属于当前租户"));
        return ImConversationService.AccountProfileDTO.builder()
                .id(account.getId())
                .accountName(account.getAccountName())
                .nickName(account.getNickName())
                .avatar(account.getAvatar())
                .status(account.getStatus())
                .orgId(account.getOrgId())
                .online(sessionRegistry.isOnline(operator == null ? null : operator.getTenantId(), accountId))
                .build();
    }
}
