package io.zz.sns.external.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.ApiLog;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 第三方平台调用日志：append-only，只提供 record / page / list，无 upsert、无事件。
 * <p>
 * 本表无 tenant_id，所有以本表为入口的查询强制传 accountId，实现层先经父账号确认归属；
 * requestSummary / error 必须脱敏，token 等敏感信息禁止写入。
 */
public interface ApiLogService {

    /** 平台接口标识，避免散落魔法字符串 */
    String API_FETCH_TOKEN = "fetch_token";
    String API_FETCH_FANS = "fetch_fans";
    String API_FETCH_ANALYSIS = "fetch_analysis";
    String API_PULL_MESSAGES = "pull_messages";
    String API_REPLY_MESSAGE = "reply_message";
    String API_PUBLISH_ARTICLE = "publish_article";

    void record(RecordReq req);

    IPage<ApiLogDTO> page(PageReq req);

    List<ApiLogDTO> list(ListReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RecordReq {
        Account.Platform platform;
        Long accountId;
        String api;
        String requestSummary;
        ApiLog.Status status;
        Integer costMs;
        String error;
        /** 内部定时任务可传空，按系统操作人归档 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        /** 必填：本表无 tenant_id，以父账号为隔离入口 */
        Long accountId;

        Account.Platform platform;
        String api;
        ApiLog.Status status;

        @CriteriaField(field = "createTime", operator = Operator.GE)
        LocalDateTime createdFrom;

        @CriteriaField(field = "createTime", operator = Operator.LT)
        LocalDateTime createdTo;

        @CriteriaField(ignore = true)
        Integer limitSize;

        public QueryWrapper<ApiLog> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, ApiLog.class);
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;

        @CriteriaField(ignore = true)
        Integer pageSize;

        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ApiLogDTO extends ApiLog {
    }
}
