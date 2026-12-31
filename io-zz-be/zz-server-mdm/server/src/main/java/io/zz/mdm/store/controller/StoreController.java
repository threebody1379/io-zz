package io.zz.mdm.store.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.foundation.entity.Address;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Attachment.FileTypeEnum;
import io.zz.mdm.foundation.entity.Contact;
import io.zz.mdm.store.domain.Store;
import io.zz.mdm.store.domain.Store.StoreType;
import io.zz.mdm.store.service.StoreService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.ConfigFieldUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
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
 * 店铺主档接口；服务内路径 /store/**，网关前缀 /mdm/**。
 */
@RestController
@RequestMapping("/store")
@RequiredArgsConstructor
public class StoreController {
    private final StoreService storeService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        // types[].ext 带参数类与字段元数据，前端按店铺类型动态渲染参数表单
        List<WebOption> storeTypes = Arrays.stream(StoreType.values())
                .map(e -> WebOption.builder()
                        .code(e.name())
                        .name(e.getDesc())
                        .ext(Map.of(
                                "configClass", e.getConfigClass().getSimpleName(),
                                "fields", ConfigFieldUtils.getConfigFields(e.getConfigClass())))
                        .build())
                .toList();
        List<WebOption> fileTypes = Arrays.stream(FileTypeEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("storeTypes", storeTypes, "fileTypes", fileTypes, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<StoreService.StoreDTO> page(@RequestBody StoreService.PageReq req) {
        return storeService.page(req);
    }

    @PostMapping("/list")
    public List<StoreService.StoreDTO> list(@RequestBody StoreService.ListReq req) {
        return storeService.list(req);
    }

    @PostMapping("/detail")
    public StoreService.StoreDTO detail(@RequestBody StoreService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        // 编辑页需要的子项未显式声明时默认装配（日志仍按需，由 needLogs 控制）
        if (req.getNeedContacts() == null) {
            req.setNeedContacts(true);
        }
        if (req.getNeedAddresses() == null) {
            req.setNeedAddresses(true);
        }
        if (req.getNeedAttachments() == null) {
            req.setNeedAttachments(true);
        }
        return storeService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public StoreService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return storeService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String shortName;
        StoreType storeType;
        Long categoryId;
        String phone;
        String address;
        String remark;
        /** 类型化参数：null 表示不修改；结构由 storeType 决定，详见 web-options 的 storeTypes[].ext */
        Map<String, Object> config;
        EnableEnum status;
        /** 乐观锁版本号：更新必须回传列表/详情拿到的值 */
        Integer version;
        /** 联系人：null 不修改，空列表清空 */
        List<Contact> contacts;
        /** 地址：null 不修改，空列表清空（最多一条默认地址） */
        List<Address> addresses;
        /** 附件：null 不修改，空列表清空 */
        List<Attachment> attachments;
        /** 需要显式置空的实体属性名，如 ["categoryId", "phone"] */
        List<String> updateNullFields;

        public StoreService.UpsertReq toReq(WebOperator operator) {
            return StoreService.UpsertReq.builder()
                    .store(Store.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .shortName(shortName)
                            .storeType(storeType)
                            .categoryId(categoryId)
                            .phone(phone)
                            .address(address)
                            .remark(remark)
                            .config(config)
                            .status(status)
                            .version(version)
                            .build())
                    .contacts(contacts)
                    .addresses(addresses)
                    .attachments(attachments)
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
