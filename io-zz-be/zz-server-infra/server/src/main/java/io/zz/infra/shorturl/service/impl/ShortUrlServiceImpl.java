package io.zz.infra.shorturl.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.shorturl.ShortUrlApi;
import io.zz.infra.shorturl.dao.ShortUrlMapper;
import io.zz.infra.shorturl.entity.ShortUrl;
import io.zz.infra.shorturl.entity.ShortUrlRule;
import io.zz.infra.shorturl.service.BeanConverter;
import io.zz.infra.shorturl.service.ShortUrlRuleService;
import io.zz.infra.shorturl.service.ShortUrlService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static io.zz.infra.shorturl.entity.ShortUrl.SHOR_CODE_PATH_PREFIX;

@Slf4j
@Service
@RequiredArgsConstructor
public class ShortUrlServiceImpl extends ServiceImpl<ShortUrlMapper, ShortUrl> implements ShortUrlService {

    private final BeanConverter beanConverter;
    private final ShortUrlRuleService shortUrlRuleService;

    @Override
    public ShortUrlApi.GetResp get(ShortUrlApi.GetReq req, WebOperator operator) {
        String ruleCode = req.getRuleCode();
        String path = req.getPath();
        ShortUrlRule rule = shortUrlRuleService.getCachedByCode(ruleCode);
        Zssert.check(rule.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS, "短链规则未启用");

        // 复用已存在的有效短链（未过期）
        ShortUrl exist = list(new QueryWrapper<ShortUrl>().eq("rule_code", ruleCode).eq("path", path).last("limit 1"))
                .stream().findFirst().orElse(null);
        if (exist != null && (exist.getCloseTime() == null || exist.getCloseTime().isAfter(LocalDateTime.now()))) {
            return ShortUrlApi.GetResp.builder()
                    .shortUrl(buildShortUrl(rule, exist.getShortCode()))
                    .closeTime(exist.getCloseTime())
                    .build();
        }

        // 不存在或已过期则新建
        LocalDateTime now = LocalDateTime.now();
        ShortUrl shortUrl = ShortUrl.builder()
                .ruleCode(ruleCode)
                .path(path)
                .shortCode(generateUniqueShortCode())
                .accessCount(0L)
                .openTime(now)
                .closeTime(rule.getExpireSec() != null && rule.getExpireSec() > 0
                        ? now.plusSeconds(rule.getExpireSec()) : null)
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .build();
        save(shortUrl);
        return ShortUrlApi.GetResp.builder()
                .shortUrl(buildShortUrl(rule, shortUrl.getShortCode()))
                .closeTime(shortUrl.getCloseTime())
                .build();
    }

    @Override
    public String resolveRedirect(String shortCode) {
        ShortUrl shortUrl = list(new QueryWrapper<ShortUrl>().eq("short_code", shortCode).last("limit 1"))
                .stream().findFirst()
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("短链不存在或已失效"));
        ShortUrlRule rule = shortUrlRuleService.getCachedByCode(shortUrl.getRuleCode());
        Zssert.check(rule.getStatus() == EnableEnum.ENABLE, ResultCode.ENTITY_NOT_FOUND, "短链不存在或已失效");

        LocalDateTime now = LocalDateTime.now();
        if (shortUrl.getCloseTime() != null && shortUrl.getCloseTime().isBefore(now)) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("短链不存在或已失效");
        }
        if (rule.getMaxAccessLimit() != null && rule.getMaxAccessLimit() > 0
                && shortUrl.getAccessCount() != null && shortUrl.getAccessCount() >= rule.getMaxAccessLimit()) {
            throw ResultCode.ENTITY_NOT_FOUND.toException("短链不存在或已失效");
        }

        // 计数并写回（先计后跳转）
        shortUrl.setAccessCount((shortUrl.getAccessCount() == null ? 0 : shortUrl.getAccessCount()) + 1);
        updateById(shortUrl);

        return buildOriginalUrl(rule, shortUrl);
    }

    @Override
    public IPage<ShortUrlDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<ShortUrl> wrapper = req.toQueryWrapper();
        IPage<ShortUrl> page = page(PageConverter.toMybatis(req, ShortUrl.class), wrapper);
        IPage<ShortUrlDTO> result = page.convert(beanConverter::fromShortUrl);
        assemble(result.getRecords(), req);
        return result;
    }

    @Override
    public List<ShortUrlDTO> list(ListReq req) {
        QueryWrapper<ShortUrl> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        List<ShortUrlDTO> dtos = list(wrapper).stream()
                .map(beanConverter::fromShortUrl)
                .collect(Collectors.toList());
        assemble(dtos, req);
        return dtos;
    }

    /**
     * 关联规则数据批量查 + group，按 needUrl 拼接完整短链 URL 与还原长链 URL。
     */
    private void assemble(List<ShortUrlDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records) || !Boolean.TRUE.equals(req.getNeedUrl())) {
            return;
        }
        Set<String> ruleCodes = records.stream().map(ShortUrlDTO::getRuleCode).collect(Collectors.toSet());
        Map<String, ShortUrlRule> ruleMap = shortUrlRuleService.list(ShortUrlRuleService.ListReq.builder()
                        .codes(ruleCodes)
                        .build()).stream()
                .collect(Collectors.toMap(ShortUrlRule::getCode, e -> e, (a, b) -> a));
        records.forEach(d -> {
            ShortUrlRule rule = ruleMap.get(d.getRuleCode());
            if (rule == null) {
                return;
            }
            d.setShortCodeUrl(buildShortUrl(rule, d.getShortCode()));
            d.setOriginalUrl(buildOriginalUrl(rule, d));
        });
    }

    /**
     * 生成全局唯一的短链码（冲突重试，极端兜底拼接纳秒）。
     */
    private String generateUniqueShortCode() {
        for (int i = 0; i < 10; i++) {
            String code = UUIDBuilder.generateCode(8);
            if (count(new QueryWrapper<ShortUrl>().eq("short_code", code)) == 0) {
                return code;
            }
        }
        return UUIDBuilder.generateCode(8) + (System.nanoTime() % 1000);
    }

    /**
     * 完整短链 = shortCodeHost + /r + shortCode。
     */
    private String buildShortUrl(ShortUrlRule rule, String shortCode) {
        String host = StringUtils.defaultString(Strings.CS.removeEnd(rule.getShortCodeHost(), "/"));
        return host + SHOR_CODE_PATH_PREFIX + "/" + shortCode;
    }

    /**
     * 还原后的长链 = originalHost + path。
     */
    private String buildOriginalUrl(ShortUrlRule rule, ShortUrl shortUrl) {
        String host = StringUtils.defaultString(Strings.CS.removeEnd(rule.getOriginalHost(), "/"));
        String path = shortUrl.getPath();
        if (path == null) {
            return host;
        }
        return path.startsWith("/") ? host + path : host + "/" + path;
    }
}
