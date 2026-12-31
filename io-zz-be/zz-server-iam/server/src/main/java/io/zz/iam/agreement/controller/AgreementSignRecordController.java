package io.zz.iam.agreement.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.context.ZzClient;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.web.context.IgnoreAuth;
import io.zz.iam.agreement.service.AgreementService;
import io.zz.iam.agreement.service.AgreementSignRecordService;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 用户协议签署记录Controller（append-only，只提供查询与签署动作）
 */
@RestController
@RequestMapping("/agreement-sign-record")
@RequiredArgsConstructor
public class AgreementSignRecordController {
    private final AgreementSignRecordService agreementSignRecordService;

    @PostMapping("/page")
    public IPage<AgreementSignRecordService.SignRecordDTO> page(@RequestBody AgreementSignRecordService.PageReq req) {
        return agreementSignRecordService.page(req);
    }

    @PostMapping("/list")
    public List<AgreementSignRecordService.SignRecordDTO> list(@RequestBody AgreementSignRecordService.ListReq req) {
        return agreementSignRecordService.list(req);
    }

    @PostMapping("/detail")
    public AgreementSignRecordService.SignRecordDTO detail(@RequestBody AgreementSignRecordService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        return agreementSignRecordService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/stat")
    public List<Map<String, Object>> stat(@RequestBody AgreementSignRecordService.StatReq req) {
        return agreementSignRecordService.stat(req);
    }

    /**
     * 当前登录账户待签署的强制协议（必须登录）
     */
    @PostMapping("/pending")
    public List<AgreementService.AgreementDTO> pending(@NotNull ZzAccount zzAccount) {
        return agreementSignRecordService.pending(AgreementSignRecordService.PendingReq.builder()
                .accountId(zzAccount.getAccountId())
                .build());
    }

    /**
     * 签署协议：未开启 REQUIRE_LOGIN 特性的协议允许匿名签署，因此该接口跳过鉴权，
     * 具体是否需要登录由 Service 按协议特性位判断。
     */
    @IgnoreAuth
    @PostMapping("/sign")
    public AgreementSignRecordService.SignDTO sign(@RequestBody @Validated SignReq req,
                                                   WebOperator operator,
                                                   ZzClient client) {
        return agreementSignRecordService.sign(req.toReq(operator, client));
    }

    @Data
    static class SignReq {
        @NotNull
        Long agreementId;
        /**
         * 应用编码：按应用校验协议适用范围；匿名签署时必填，还需用它解析租户
         */
        String appCode;
        String version;
        String fingerprint;

        public AgreementSignRecordService.SignReq toReq(WebOperator operator, ZzClient client) {
            return AgreementSignRecordService.SignReq.builder()
                    .agreementId(agreementId)
                    .appCode(appCode)
                    .signIp(client == null ? null : client.getIp())
                    .signOs(client == null || client.getOs() == null ? null : client.getOs().name())
                    .signVersion(version)
                    .signFingerprint(fingerprint)
                    .operator(operator)
                    .build();
        }
    }
}
