package io.zz.infra.seqno.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.seqno.SeqnoApi;
import io.zz.infra.seqno.codec.CodeRenderer;
import io.zz.infra.seqno.entity.SeqnoScene;
import io.zz.infra.seqno.service.SeqnoSceneService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.common.web.context.ZzUser;
import io.zz.support.web.context.IgnoreAuth;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 发号器 HTTP 入口：场景 CRUD、原子发号。
 * 实现 {@link SeqnoApi} 供其它服务声明式调用；管理类接口（page/list/detail/upsert/stat/web-options）仅本地前端使用。
 */
@RestController
@RequestMapping("/seqno")
@RequiredArgsConstructor
public class SeqnoController implements SeqnoApi {

    private final SeqnoSceneService sceneService;
    private final CodeRenderer codeRenderer;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList();
        List<WebOption> resetTypes = Arrays.stream(SeqnoScene.ResetType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build()).toList();
        List<WebOption> segmentTypes = codeRenderer.supportedTypes().stream()
                .map(t -> WebOption.builder().code(t).name(t).build()).toList();
        return Map.of("statuses", statuses, "resetTypes", resetTypes, "segmentTypes", segmentTypes);
    }

    @PostMapping("/page")
    public IPage<SeqnoSceneService.SeqnoSceneDTO> page(@RequestBody SeqnoSceneService.PageReq req) {
        return sceneService.page(req);
    }

    @PostMapping("/list")
    public List<SeqnoSceneService.SeqnoSceneDTO> list(@RequestBody SeqnoSceneService.ListReq req) {
        return sceneService.list(req);
    }

    @PostMapping("/detail")
    public SeqnoSceneService.SeqnoSceneDTO detail(@RequestBody SeqnoSceneService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return sceneService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SeqnoSceneService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return sceneService.upsert(req.toReq(operator));
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody SeqnoSceneService.StatReq req) {
        return sceneService.stat(req);
    }

    @Override
    @IgnoreAuth
    @PostMapping("/generate")
    public SeqnoApi.GenerateResp generate(@RequestBody @Validated SeqnoApi.GenerateReq req) {
        // 服务间声明式调用，调用方服务名由 Zz-Servername 注入，按场景归属服务白名单校验
        return sceneService.generate(req,
                ZzContext.getUserOpt().map(ZzUser::toOperator).orElse(WebOperator.SYS),
                ZzContext.getCallerServername());
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        List<String> owner;
        String prefix;
        String pattern;
        String datePattern;
        Integer seqLength;
        Long seqStart;
        Integer step;
        SeqnoScene.ResetType resetType;
        Long currentValue;
        String lastIssueDate;
        EnableEnum status;
        String remark;

        public SeqnoSceneService.UpsertReq toReq(WebOperator operator) {
            return SeqnoSceneService.UpsertReq.builder()
                    .scene(SeqnoScene.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .owner(owner)
                            .prefix(prefix)
                            .pattern(pattern)
                            .datePattern(datePattern)
                            .seqLength(seqLength)
                            .seqStart(seqStart)
                            .step(step)
                            .resetType(resetType)
                            .currentValue(currentValue)
                            .lastIssueDate(lastIssueDate)
                            .status(status)
                            .remark(remark)
                            .build())
                    .sceneDesc("更新发号场景")
                    .operator(operator)
                    .build();
        }
    }
}
