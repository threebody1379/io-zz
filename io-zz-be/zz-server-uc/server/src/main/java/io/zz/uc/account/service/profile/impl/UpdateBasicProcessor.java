package io.zz.uc.account.service.profile.impl;

import io.zz.mdm.person.PersonApi;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.uc.account.RefType;
import io.zz.uc.account.entity.Account;
import io.zz.uc.account.service.AccountService;
import io.zz.uc.account.service.profile.AccountProfileProcessor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 姓名 / 性别属于人员基本信息，经人员主数据维护；头像属于账号资料，落 uc_account。
 */
@Component
@RequiredArgsConstructor
public class UpdateBasicProcessor implements AccountProfileProcessor {
    private final PersonApi personApi;
    private final AccountService accountService;

    @Override
    public ProcessResult process(ProfileContext context) {
        Param param = JsonUtil.toObject(context.getParams(), Param.class);
        Zssert.checkNonNull(param, ResultCode.INVALID_PARAMS, "请求参数不能为空");

        if (param.getNickName() != null || param.getGender() != null) {
            Account account = context.getAccount();
            Zssert.isTrue(account.getRefType() == RefType.MDM_PERSON, ResultCode.INVALID_PARAMS,
                    "当前账号未关联人员，无法更新姓名/性别");
            Long refId = account.getRefId();
            Zssert.checkNonNull(refId, ResultCode.INVALID_PARAMS, "当前账号未关联人员，无法更新姓名/性别");
            personApi.upsert(PersonApi.UpsertReq.builder()
                    .id(refId)
                    .name(param.getNickName())
                    .gender(param.getGender())
                    .build());
        }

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
        private String nickName;
        private GenderEnum gender;
        private String avatar;
    }
}
