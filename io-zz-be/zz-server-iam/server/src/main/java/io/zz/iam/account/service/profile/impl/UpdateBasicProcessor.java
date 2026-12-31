package io.zz.iam.account.service.profile.impl;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.iam.account.entity.Account;
import io.zz.iam.account.service.AccountService;
import io.zz.iam.account.service.profile.AccountProfileProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 头像属于账号资料，落 iam_account；姓名 / 性别由人员主数据自行维护。
 */
@Component
@RequiredArgsConstructor
public class UpdateBasicProcessor implements AccountProfileProcessor {
    private final AccountService accountService;

    @Override
    public ProcessResult process(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        Zssert.checkNonNull(param, ResultCode.INVALID_PARAMS, "请求参数不能为空");

        if (param.getAvatar() != null) {
            accountService.upsert(AccountService.UpsertReq.builder()
                    .account(Account.builder()
                            .id(context.getAccount().getId())
                            .avatar(param.getAvatar())
                            .build())
                    .scene(context.getScene())
                    .operator(context.getOperator())
                    .build());
        }

        return ProcessResult.success();
    }

    @Data
    private static class Param {
        private String avatar;
    }
}
