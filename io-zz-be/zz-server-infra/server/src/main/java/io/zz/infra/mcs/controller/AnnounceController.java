package io.zz.infra.mcs.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.mcs.dao.AnnounceMapper;
import io.zz.infra.mcs.dao.AnnounceViewLogMapper;
import io.zz.infra.mcs.entity.Announce;
import io.zz.infra.mcs.entity.AnnounceViewLog;
import io.zz.infra.mcs.service.AnnounceService;
import io.zz.infra.mcs.sse.AnnounceSseNotifier;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.web.response.IgnoreResponseWrapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@RestController
@RequestMapping("/announce")
@RequiredArgsConstructor
public class AnnounceController {
    private final AnnounceService announceService;
    private final AnnounceMapper announceMapper;
    private final AnnounceViewLogMapper announceViewLogMapper;
    private final AnnounceSseNotifier announceSseNotifier;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> features = Arrays.stream(Announce.Feature.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> statuses = Arrays.stream(Announce.Status.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        List<WebOption> scopes = Arrays.stream(Announce.Scope.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .build())
                .toList();
        return Map.of("features", features, "statuses", statuses, "scopes", scopes);
    }

    @PostMapping("/page")
    public IPage<AnnounceService.AnnounceDTO> page(@RequestBody AnnounceService.PageReq req, WebOperator operator) {
        req.setOperator(operator);
        return announceService.page(req);
    }

    @PostMapping("/list")
    public List<AnnounceService.AnnounceDTO> list(@RequestBody AnnounceService.ListReq req, WebOperator operator) {
        req.setOperator(operator);
        return announceService.list(req);
    }

    /**
     * C 端公告 SSE 订阅：服务端只推送「公告已变更」信号，
     * 客户端收到后按自身权限重新调用 {@code /announce/list} 获取未读列表。
     * 使用 POST 与项目接口约定保持一致；fetch 直连，不经过响应信封。
     */
    @IgnoreResponseWrapper
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(WebOperator operator) {
        Zssert.checkNonNull(operator.getOperatorId(), "未登录用户无法订阅公告");
        return announceSseNotifier.subscribe();
    }

    @PostMapping("/detail")
    public AnnounceService.AnnounceDTO detail(@RequestBody AnnounceService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return announceService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public AnnounceService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return announceService.upsert(req.toReq(operator));
    }

    /**
     * C 端已读上报：重复上报幂等。逻辑直接在本层完成（已读上报属轻量写操作）。
     */
    @PostMapping("/view")
    public void view(@RequestBody @Validated ViewReq req, WebOperator operator) {
        Long accountId = operator.getOperatorId();
        Zssert.checkNonNull(accountId, "未登录用户无法上报已读");
        Long announceId = req.getAnnounceId();
        Zssert.checkNonNull(announceId, "公告ID不能为空");

        Announce announce = announceMapper.selectById(announceId);
        Zssert.checkNonNull(announce, ResultCode.ENTITY_NOT_FOUND, "公告不存在");

        // 幂等：一条公告一个用户只记一条
        AnnounceViewLog exist = announceViewLogMapper.selectOne(
                com.baomidou.mybatisplus.core.toolkit.Wrappers.<AnnounceViewLog>lambdaQuery()
                        .eq(AnnounceViewLog::getAnnounceId, announceId)
                        .eq(AnnounceViewLog::getAccountId, accountId)
                        .last("limit 1"));
        Optional.ofNullable(exist).orElseGet(() -> {
            AnnounceViewLog created = AnnounceViewLog.builder()
                    .announceId(announceId)
                    .accountId(accountId)
                    .viewTime(LocalDateTime.now())
                    .creator(operator.getOperatorName())
                    .creatorId(operator.getOperatorId())
                    .build();
            announceViewLogMapper.insert(created);
            return created;
        });
        // 已读会改变未读列表，通知所有订阅者按自身权限重新拉取
        announceSseNotifier.notifyChanged();
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String bizType;
        String title;
        String content;
        Announce.Status status;
        Announce.Scope scope;
        Set<Long> scopeIds;
        LocalDateTime expireTime;
        Integer priority;
        Set<Announce.Feature> enabledFeatures;
        Set<Announce.Feature> disabledFeatures;

        public AnnounceService.UpsertReq toReq(WebOperator operator) {
            return AnnounceService.UpsertReq.builder()
                    .announce(Announce.builder()
                            .id(id)
                            .bizType(bizType)
                            .title(title)
                            .content(content)
                            .status(status)
                            .scope(scope)
                            .scopeIds(scopeIds)
                            .expireTime(expireTime)
                            .priority(priority)
                            .build())
                    .enableFeatures(enabledFeatures)
                    .disableFeatures(disabledFeatures)
                    .scene("更新公告")
                    .operator(operator)
                    .build();
        }
    }

    @Data
    static class ViewReq {
        Long announceId;
    }
}
