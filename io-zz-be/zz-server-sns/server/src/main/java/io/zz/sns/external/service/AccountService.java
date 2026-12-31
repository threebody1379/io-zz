package io.zz.sns.external.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.sns.external.entity.Account;
import io.zz.support.common.enums.EnableEnum;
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
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * SNS 账号主档：page / list / detail / upsert；status 启停，不物理删除。
 * <p>
 * 请求 / 返回模型一律定义在 Service 接口内，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 * 身份字段（platform / accountType / platformAccountId）创建后不可修改；
 * appSecret 对外一律打码，编辑留空表示不修改。
 */
public interface AccountService {

    IPage<AccountDTO> page(PageReq pageReq);

    List<AccountDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        Account.Platform platform;

        Account.AccountType accountType;

        String platformAccountId;

        String appId;

        @CriteriaField(field = "nickname", operator = Operator.LIKE)
        String nicknameLike;

        EnableEnum status;

        /** 关键字：同时匹配昵称 / 平台账号ID / appId（OR），不涉及加密列 */
        @CriteriaField(ignore = true)
        String keyword;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Account, ?>> orderByAsc;

        public QueryWrapper<Account> toQueryWrapper() {
            QueryWrapper<Account> wrapper = QueryWrapperHelper.fromBean(this, Account.class);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(Account::getNickname, kw)
                        .or().like(Account::getPlatformAccountId, kw)
                        .or().like(Account::getAppId, kw));
            }
            return wrapper;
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
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Account account;
        /** 需要显式置空的实体属性名（Java 属性名，目前仅 config / remark 可空） */
        List<String> updateNullFields;
        /** 由 Controller 从登录上下文注入 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        AccountDTO account;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class AccountDTO extends Account {
    }
}
