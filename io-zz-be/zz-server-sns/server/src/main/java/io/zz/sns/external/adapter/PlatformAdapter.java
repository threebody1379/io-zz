package io.zz.sns.external.adapter;

import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.AnalysisSnapshot;
import io.zz.sns.external.entity.Article;
import io.zz.sns.external.entity.Message;
import io.zz.support.common.exception.ResultCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 外部平台适配层：统一 token 获取与粉丝拉取入口，平台差异由各实现承载。
 * <p>
 * 框架阶段只定义契约；HTTP 调用、签名、翻页、限流、平台错误码映射留待具体接入。
 * 本接口不直接写库，每次平台调用由调用方通过 {@code ApiLogService} 记录日志。
 */
public interface PlatformAdapter {

    Account.Platform platform();

    /** 平台是否已完成真实接入；未接入时定时任务跳过，手动同步仍给出明确提示 */
    default boolean supported() {
        return true;
    }

    /** 获取 / 刷新平台访问令牌，不负责持久化（由账号令牌服务写回） */
    TokenDTO fetchToken(Account account);

    /** 按游标分页拉取粉丝 */
    FanPageDTO fetchFans(Account account, FanQuery query);

    /**
     * 按指标类型 + 日期区间拉取分析指标，一个统计日一条快照。
     * 未接入分析能力的平台保留默认拒绝，由调用方给出明确提示，不静默返回空数据。
     */
    default List<AnalysisDTO> fetchAnalysis(Account account, AnalysisQuery query) {
        throw ResultCode.INVALID_PARAMS.toException("平台[%s]分析数据尚未接入", platform());
    }

    /**
     * 按游标分页拉取私信消息；无主动拉取能力的平台（如微信走事件回调）保留默认拒绝，
     * 调用方据此给出明确提示，不静默返回空数据。
     */
    default MessagePageDTO pullMessages(Account account, MessageQuery query) {
        throw ResultCode.INVALID_PARAMS.toException("平台[%s]私信不支持主动拉取", platform());
    }

    /** 回复私信：只做平台调用，本地消息落库由调用方完成 */
    ReplyResultDTO replyMessage(Account account, ReplyMessageCommand command);

    /**
     * 发布文章：只做平台调用，本地草稿状态与发布结果回写由调用方完成。
     * 未接入的平台保留默认拒绝，由调用方给出明确提示，不静默成功。
     */
    default PublishArticleDTO publishArticle(Account account, PublishArticleCommand command) {
        throw ResultCode.INVALID_PARAMS.toException("平台[%s]文章发布尚未接入", platform());
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class TokenDTO {
        String accessToken;
        String refreshToken;
        String tokenType;
        String scope;
        LocalDateTime expiresAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FanQuery {
        /** 平台游标；首页传空 */
        String cursor;
        /** 单次拉取条数 */
        Integer size;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FanDTO {
        String platformFanId;
        String unionId;
        String nickname;
        String avatarUrl;
        LocalDateTime followTime;
        /** 平台差异扩展，只放非检索字段 */
        Map<String, Object> ext;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class FanPageDTO {
        List<FanDTO> fans;
        String nextCursor;
        Boolean hasMore;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AnalysisQuery {
        AnalysisSnapshot.MetricType metricType;
        /** 开始日期（含） */
        LocalDate statDate;
        /** 结束日期（含）；为空时与 statDate 相同 */
        LocalDate endDate;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AnalysisDTO {
        AnalysisSnapshot.MetricType metricType;
        /** 指标归属日期 */
        LocalDate statDate;
        /** 实际采集时间；为空时由同步编排补当前时间 */
        LocalDateTime collectTime;
        /** 平台原始指标，键取 AnalysisSnapshot.MetricKey */
        Map<String, Object> metrics;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class MessageQuery {
        /** 平台游标；首页传空 */
        String cursor;
        /** 单次拉取条数 */
        Integer size;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PlatformMessageDTO {
        /** 平台会话 ID；微信没有独立会话 ID，用对端 openid 代替 */
        String platformConversationId;
        String platformFanId;
        String platformMessageId;
        Message.MessageDirection direction;
        Message.MessageType messageType;
        String content;
        LocalDateTime sendTime;
        /** 平台原始字段，只放非检索内容 */
        Map<String, Object> ext;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class MessagePageDTO {
        List<PlatformMessageDTO> messages;
        String nextCursor;
        Boolean hasMore;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ReplyMessageCommand {
        String platformFanId;
        String content;
        Message.MessageType messageType;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ReplyResultDTO {
        /** 平台返回的消息 ID，可能为空 */
        String platformMessageId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PublishArticleCommand {
        Article.ContentType contentType;
        String title;
        String content;
        String coverUrl;
        /** 微信图文摘要 */
        String digest;
        /** 微信永久素材封面 media_id */
        String thumbMediaId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PublishArticleDTO {
        /** 平台返回的发布任务 / 文章 ID */
        String platformArticleId;
        LocalDateTime publishTime;
    }
}
