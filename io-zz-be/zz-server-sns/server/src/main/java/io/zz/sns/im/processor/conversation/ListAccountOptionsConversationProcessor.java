package io.zz.sns.im.processor.conversation;

import io.zz.iam.account.AccountApi;
import io.zz.sns.im.service.ImConversationService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class ListAccountOptionsConversationProcessor implements ImConversationProcessor {

    private final AccountApi accountApi;

    @Override
    public ImConversationAction action() {
        return ImConversationAction.LIST_ACCOUNT_OPTIONS;
    }

    @Override
    public Object process(Object... args) {
        return listAccountOptions((String) args[0]);
    }

    public List<ImConversationService.AccountOptionDTO> listAccountOptions(String keyword) {
        // ids 传空时 AccountApi.list 按当前租户返回最多 200 个账号（IAM 租户插件自动过滤）
        List<AccountApi.AccountVO> accounts = accountApi.list(
                AccountApi.ListByIdsReq.builder().build());
        String normalizedKeyword = StringUtils.trimToEmpty(keyword).toLowerCase();
        return accounts.stream()
                .filter(account -> normalizedKeyword.isEmpty()
                        || StringUtils.containsIgnoreCase(account.getAccountName(), normalizedKeyword)
                        || StringUtils.containsIgnoreCase(account.getNickName(), normalizedKeyword))
                .map(account -> ImConversationService.AccountOptionDTO.builder()
                        .id(account.getId())
                        .accountName(account.getAccountName())
                        .nickName(account.getNickName())
                        .build())
                .toList();
    }
}
