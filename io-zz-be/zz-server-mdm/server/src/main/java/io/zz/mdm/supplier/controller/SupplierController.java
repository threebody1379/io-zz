package io.zz.mdm.supplier.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.foundation.entity.Address;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Attachment.FileTypeEnum;
import io.zz.mdm.foundation.entity.Bank;
import io.zz.mdm.foundation.entity.Bank.AccountType;
import io.zz.mdm.foundation.entity.Contact;
import io.zz.mdm.supplier.domain.Supplier;
import io.zz.mdm.supplier.domain.Supplier.SupplierType;
import io.zz.mdm.supplier.service.SupplierService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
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
 * 供应商主档接口；服务内路径 /supplier/**，网关前缀 /mdm/**。
 */
@RestController
@RequestMapping("/supplier")
@RequiredArgsConstructor
public class SupplierController {
    private final SupplierService supplierService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> supplierTypes = Arrays.stream(SupplierType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> accountTypes = Arrays.stream(AccountType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> fileTypes = Arrays.stream(FileTypeEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("supplierTypes", supplierTypes, "accountTypes", accountTypes,
                "fileTypes", fileTypes, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<SupplierService.SupplierDTO> page(@RequestBody SupplierService.PageReq req) {
        return supplierService.page(req);
    }

    @PostMapping("/list")
    public List<SupplierService.SupplierDTO> list(@RequestBody SupplierService.ListReq req) {
        return supplierService.list(req);
    }

    @PostMapping("/detail")
    public SupplierService.SupplierDTO detail(@RequestBody SupplierService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        // 编辑页需要的子项未显式声明时默认装配（日志仍按需，由 needLogs 控制）
        if (req.getNeedContacts() == null) {
            req.setNeedContacts(true);
        }
        if (req.getNeedBanks() == null) {
            req.setNeedBanks(true);
        }
        if (req.getNeedAddresses() == null) {
            req.setNeedAddresses(true);
        }
        if (req.getNeedAttachments() == null) {
            req.setNeedAttachments(true);
        }
        return supplierService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SupplierService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return supplierService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String shortName;
        SupplierType supplierType;
        Long categoryId;
        String taxNo;
        String address;
        String remark;
        EnableEnum status;
        /** 乐观锁版本号：更新必须回传列表/详情拿到的值 */
        Integer version;
        /** 联系人：null 不修改，空列表清空 */
        List<Contact> contacts;
        /** 银行账户：null 不修改，空列表清空 */
        List<Bank> banks;
        /** 地址：null 不修改，空列表清空（最多一条默认地址） */
        List<Address> addresses;
        /** 附件：null 不修改，空列表清空 */
        List<Attachment> attachments;
        /** 需要显式置空的实体属性名，如 ["categoryId", "taxNo"] */
        List<String> updateNullFields;

        public SupplierService.UpsertReq toReq(WebOperator operator) {
            return SupplierService.UpsertReq.builder()
                    .supplier(Supplier.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .shortName(shortName)
                            .supplierType(supplierType)
                            .categoryId(categoryId)
                            .taxNo(taxNo)
                            .address(address)
                            .remark(remark)
                            .status(status)
                            .version(version)
                            .build())
                    .contacts(contacts)
                    .banks(banks)
                    .addresses(addresses)
                    .attachments(attachments)
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
