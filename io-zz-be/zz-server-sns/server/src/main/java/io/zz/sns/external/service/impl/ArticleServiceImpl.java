package io.zz.sns.external.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.external.adapter.PlatformAdapter;
import io.zz.sns.external.adapter.PlatformAdapterRegistry;
import io.zz.sns.external.dao.AccountMapper;
import io.zz.sns.external.dao.ArticleMapper;
import io.zz.sns.external.entity.Account;
import io.zz.sns.external.entity.ApiLog;
import io.zz.sns.external.entity.Article;
import io.zz.sns.external.event.inner.ArticleEventCode;
import io.zz.sns.external.event.inner.payload.ArticleUpsertedPayload;
import io.zz.sns.external.service.AccountService;
import io.zz.sns.external.service.ApiLogService;
import io.zz.sns.external.service.ArticleService;
import io.zz.sns.external.service.BeanConverter;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ArticleServiceImpl extends ServiceImpl<ArticleMapper, Article> implements ArticleService {

    /** 建表时仅 content / ext 可显式置空；cover_url 等非空列用空串清空 */
    private static final Set<String> NULLABLE_FIELDS = Set.of("content", "ext");

    /** 只有草稿与发布失败的文章允许编辑；发布中 / 已发布的内容保持不变 */
    private static final Set<Article.ArticleStatus> EDITABLE_STATUSES = Set.of(
            Article.ArticleStatus.DRAFT, Article.ArticleStatus.PUBLISH_FAILED);

    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;
    private final AccountMapper accountMapper;
    private final AccountService accountService;
    private final PlatformAdapterRegistry adapterRegistry;
    private final ApiLogService apiLogService;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Article article = req.getArticle();
        Zssert.checkNonNull(article, "文章信息不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：身份字段不可变校验 + 事件 oldValue
        ArticleDTO exist = Optional.ofNullable(article.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        Zssert.check(article.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "文章不存在");

        if (exist == null) {
            Zssert.checkNonNull(article.getAccountId(), ResultCode.INVALID_PARAMS, "所属账号不能为空");
            Zssert.checkStringNotEmpty(article.getTitle(), ResultCode.INVALID_PARAMS, "标题不能为空");
            Account account = loadAccount(article.getAccountId());
            if (article.getPlatform() != null) {
                Zssert.check(article.getPlatform() == account.getPlatform(),
                        ResultCode.INVALID_PARAMS, "平台与所属账号不一致");
            }
            // platform 从账号推导；发布结果字段由发布流程维护，不接受前端写入
            article.setPlatform(account.getPlatform());
            article.setPlatformArticleId(null);
            article.setPublishTime(null);
            article.setPublishError(null);
            article.setStatus(Article.ArticleStatus.DRAFT);
            if (article.getContentType() == null) {
                article.setContentType(Article.ContentType.TEXT);
            }
        } else {
            Zssert.check(article.getAccountId() == null || article.getAccountId().equals(exist.getAccountId()),
                    ResultCode.INVALID_PARAMS, "所属账号不能修改");
            Zssert.check(article.getPlatform() == null || article.getPlatform() == exist.getPlatform(),
                    ResultCode.INVALID_PARAMS, "平台不能修改");
            Zssert.check(EDITABLE_STATUSES.contains(exist.getStatus()),
                    ResultCode.INVALID_PARAMS, "已发布或发布中的文章不可修改");
            if (article.getTitle() != null) {
                Zssert.checkStringNotEmpty(article.getTitle(), ResultCode.INVALID_PARAMS, "标题不能为空");
            }
            article.setPlatform(exist.getPlatform());
            article.setAccountId(exist.getAccountId());
            article.setPlatformArticleId(exist.getPlatformArticleId());
            article.setPublishTime(exist.getPublishTime());
            article.setPublishError(exist.getPublishError());
            article.setStatus(exist.getStatus());
        }

        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        req.setUpdateNullFields(nullFields);

        boolean isChanged;
        if (exist == null) {
            article.setCreator(req.getOperator().getOperatorName());
            article.setCreatorId(req.getOperator().getOperatorId());
            article.setModifier(req.getOperator().getOperatorName());
            article.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            try {
                save(article);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("该文章已存在");
            }
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(article, "id");
            article.setModifier(req.getOperator().getOperatorName());
            article.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(article);
            if (!nullFields.isEmpty()) {
                UpdateWrapper<Article> nullUpdater = Wrappers.<Article>update().eq("id", article.getId())
                        .set("modifier", req.getOperator().getOperatorName())
                        .set("modifier_id", req.getOperator().getOperatorId());
                for (String field : nullFields) {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Article.class, field), null);
                }
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        ArticleDTO upserted = reload(article.getId());
        if (isChanged) {
            eventProducer.send(ArticleEventCode.ARTICLE_UPSERTED,
                    ArticleUpsertedPayload.builder().newValue(upserted).oldValue(exist).build());
        }
        return UpsertDTO.builder().article(upserted).build();
    }

    @Override
    public ArticleDTO publish(PublishReq req) {
        Zssert.checkNonNull(req, "发布请求不能为空");
        Zssert.checkNonNull(req.getId(), ResultCode.INVALID_PARAMS, "文章ID不能为空");
        WebOperator operator = req.getOperator() == null ? WebOperator.EMPTY : req.getOperator();

        ArticleDTO exist = list(ListReq.builder().id(req.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(exist.getStatus() == Article.ArticleStatus.DRAFT
                        || exist.getStatus() == Article.ArticleStatus.PUBLISH_FAILED,
                ResultCode.INVALID_PARAMS, "仅草稿或发布失败的文章可以发布");
        Zssert.checkStringNotEmpty(exist.getTitle(), ResultCode.INVALID_PARAMS, "标题不能为空");
        Zssert.checkStringNotEmpty(exist.getContent(), ResultCode.INVALID_PARAMS, "正文不能为空");

        Account account = loadAccount(exist.getAccountId());
        PlatformAdapter adapter = adapterRegistry.getAdapter(account.getPlatform());
        Zssert.check(adapter.supported(), ResultCode.INVALID_PARAMS,
                "平台[%s]文章发布尚未接入", account.getPlatform());

        // 先落发布中，避免用户重复点击；平台调用不放在事务里
        updateStatus(exist.getId(), Article.ArticleStatus.PUBLISHING, null, null, null, operator);

        long start = System.currentTimeMillis();
        ApiLog.Status apiStatus = ApiLog.Status.SUCCESS;
        String error = null;
        try {
            PlatformAdapter.PublishArticleDTO result = adapter.publishArticle(account, toCommand(exist));
            String platformArticleId = result == null ? null : result.getPlatformArticleId();
            Zssert.checkStringNotEmpty(platformArticleId, ResultCode.NETWORK_FAILURE, "平台未返回文章ID");
            LocalDateTime publishTime = result.getPublishTime() == null
                    ? LocalDateTime.now() : result.getPublishTime();
            updateStatus(exist.getId(), Article.ArticleStatus.PUBLISHED,
                    platformArticleId, publishTime, null, operator);
            return fire(exist, operator);
        } catch (BusinessException e) {
            apiStatus = ApiLog.Status.FAILURE;
            error = e.getMessage();
            return fail(exist, error, operator);
        } catch (Exception e) {
            apiStatus = ApiLog.Status.FAILURE;
            error = e.getMessage();
            log.warn("sns article publish failed: id={}", exist.getId(), e);
            return fail(exist, error, operator);
        } finally {
            apiLogService.record(ApiLogService.RecordReq.builder()
                    .platform(account.getPlatform())
                    .accountId(account.getId())
                    .api(ApiLogService.API_PUBLISH_ARTICLE)
                    .requestSummary(String.format("articleId=%s,titleLength=%s,contentType=%s",
                            exist.getId(), StringUtils.length(exist.getTitle()), exist.getContentType()))
                    .status(apiStatus)
                    .costMs((int) (System.currentTimeMillis() - start))
                    .error(error)
                    .operator(operator)
                    .build());
        }
    }

    @Override
    public IPage<ArticleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<ArticleDTO> result = page(PageConverter.toMybatis(req, Article.class), req.toQueryWrapper())
                .convert(beanConverter::fromArticle);
        assemble(result.getRecords());
        return result;
    }

    @Override
    public List<ArticleDTO> list(ListReq req) {
        QueryWrapper<Article> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        List<ArticleDTO> records = list(wrapper).stream()
                .map(beanConverter::fromArticle)
                .toList();
        assemble(records);
        return records;
    }

    private Account loadAccount(Long accountId) {
        Zssert.checkNonNull(accountId, ResultCode.INVALID_PARAMS, "账号ID不能为空");
        Account account = accountMapper.selectById(accountId);
        Zssert.checkNonNull(account, ResultCode.ENTITY_NOT_FOUND, "账号不存在");
        Zssert.check(account.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS, "账号已停用");
        return account;
    }

    private ArticleDTO reload(Long id) {
        return list(ListReq.builder().id(id).build()).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    /** 发布结果字段一次更新到位，避免 updateById 忽略 null 导致旧错误残留 */
    private void updateStatus(Long id, Article.ArticleStatus status, String platformArticleId,
                              LocalDateTime publishTime, String publishError, WebOperator operator) {
        UpdateWrapper<Article> wrapper = Wrappers.<Article>update().eq("id", id)
                .set(EntityColumnUtils.columnOf(Article.class, "status"), status)
                .set(EntityColumnUtils.columnOf(Article.class, "platformArticleId"), platformArticleId)
                .set(EntityColumnUtils.columnOf(Article.class, "publishTime"), publishTime)
                .set(EntityColumnUtils.columnOf(Article.class, "publishError"), publishError)
                .set("modifier", operator.getOperatorName())
                .set("modifier_id", operator.getOperatorId());
        update(wrapper);
    }

    private static PlatformAdapter.PublishArticleCommand toCommand(Article article) {
        Map<String, Object> ext = article.getExt();
        return PlatformAdapter.PublishArticleCommand.builder()
                .contentType(article.getContentType())
                .title(article.getTitle())
                .content(article.getContent())
                .coverUrl(article.getCoverUrl())
                .digest(extString(ext, "digest"))
                .thumbMediaId(extString(ext, "thumbMediaId"))
                .build();
    }

    private static String extString(Map<String, Object> ext, String key) {
        if (ext == null) {
            return null;
        }
        Object value = ext.get(key);
        return value == null ? null : String.valueOf(value);
    }

    /** 失败状态回写 + 事件，错误信息脱敏截断后展示给前端 */
    private ArticleDTO fail(ArticleDTO oldValue, String message, WebOperator operator) {
        String sanitized = StringUtils.abbreviate(StringUtils.defaultString(message)
                .replace('\n', ' ').replace('\r', ' '), 512);
        updateStatus(oldValue.getId(), Article.ArticleStatus.PUBLISH_FAILED,
                null, null, sanitized, operator);
        return fire(oldValue, operator);
    }

    private ArticleDTO fire(ArticleDTO oldValue, WebOperator operator) {
        ArticleDTO updated = reload(oldValue.getId());
        eventProducer.send(ArticleEventCode.ARTICLE_UPSERTED,
                ArticleUpsertedPayload.builder().newValue(updated).oldValue(oldValue).build());
        return updated;
    }

    /** 账号展示名批量装配，禁止循环查库 */
    private void assemble(List<ArticleDTO> records) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> accountIds = records.stream().map(Article::getAccountId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (accountIds.isEmpty()) {
            return;
        }
        Map<Long, String> accountNames = accountService.list(
                        AccountService.ListReq.builder().ids(accountIds).limitSize(200).build())
                .stream()
                .collect(Collectors.toMap(AccountService.AccountDTO::getId,
                        account -> StringUtils.defaultIfBlank(account.getNickname(), account.getPlatformAccountId()),
                        (a, b) -> a));
        records.forEach(record -> record.setAccountName(accountNames.get(record.getAccountId())));
    }
}
