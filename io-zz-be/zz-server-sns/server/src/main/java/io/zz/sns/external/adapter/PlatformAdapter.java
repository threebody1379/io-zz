package io.zz.sns.external.adapter;

import io.zz.sns.external.entity.Account;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
}
