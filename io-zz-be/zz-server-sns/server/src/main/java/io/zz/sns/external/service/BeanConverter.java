package io.zz.sns.external.service;

import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.AccountToken;
import io.zz.sns.external.entity.AnalysisSnapshot;
import io.zz.sns.external.entity.ApiLog;
import io.zz.sns.external.entity.Article;
import io.zz.sns.external.entity.Conversation;
import io.zz.sns.external.entity.Fan;
import io.zz.sns.external.entity.Message;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BeanConverter {

    /**
     * 必须禁用 builder：DTO 带 @SuperBuilder 时 MapStruct 默认走 builder，
     * 首字母小写、第二个字母大写的属性（如 appId）可能被静默跳过。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    AccountService.AccountDTO fromAccount(Account account);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ApiLogService.ApiLogDTO fromApiLog(ApiLog apiLog);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    FanService.FanDTO fromFan(Fan fan);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ArticleService.ArticleDTO fromArticle(Article article);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AnalysisService.AnalysisSnapshotDTO fromAnalysisSnapshot(AnalysisSnapshot snapshot);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AccountTokenService.AccountTokenDTO fromAccountToken(AccountToken accountToken);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    ConversationService.ConversationDTO fromConversation(Conversation conversation);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    MessageService.MessageDTO fromMessage(Message message);
}
