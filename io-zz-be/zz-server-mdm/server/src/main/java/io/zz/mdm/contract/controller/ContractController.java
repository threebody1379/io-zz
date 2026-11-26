package io.zz.mdm.contract.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.mdm.contract.domain.Contract;
import io.zz.mdm.contract.domain.Contract.ContractNature;
import io.zz.mdm.contract.domain.Contract.ContractType;
import io.zz.mdm.contract.domain.Contract.PartyBType;
import io.zz.mdm.contract.service.ContractService;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Attachment.FileTypeEnum;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 合同主档接口；服务内路径 /contract/**，网关前缀 /mdm/**。
 */
@RestController
@RequestMapping("/contract")
@RequiredArgsConstructor
public class ContractController {
    private final ContractService contractService;

    @PostMapping("/web-options")
    public Map<String, Object> webOptions() {
        List<WebOption> partyBTypes = Arrays.stream(PartyBType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> contractTypes = Arrays.stream(ContractType.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> natures = Arrays.stream(ContractNature.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> fileTypes = Arrays.stream(FileTypeEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        List<WebOption> statuses = Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .toList();
        return Map.of("partyBTypes", partyBTypes, "contractTypes", contractTypes,
                "natures", natures, "fileTypes", fileTypes, "statuses", statuses);
    }

    @PostMapping("/page")
    public IPage<ContractService.ContractDTO> page(@RequestBody ContractService.PageReq req) {
        return contractService.page(req);
    }

    @PostMapping("/list")
    public List<ContractService.ContractDTO> list(@RequestBody ContractService.ListReq req) {
        return contractService.list(req);
    }

    @PostMapping("/detail")
    public ContractService.ContractDTO detail(@RequestBody ContractService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        if (req.getNeedAttachments() == null) {
            req.setNeedAttachments(true);
        }
        return contractService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public ContractService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return contractService.upsert(req.toReq(operator));
    }

    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        /** 合同类型（缺省 OTHER；由 web-options 下发） */
        ContractType contractType;
        /** 合同性质（缺省 MASTER；由 web-options 下发） */
        ContractNature contractNature;
        /** 原始 PDF 访问地址（签署原件扫描件） */
        String originPdfUrl;
        /** 甲方组织 ID：md_org.id 且 org_type = COMPANY，创建后不可修改 */
        Long partyAOrgId;
        /** 乙方类型：SUPPLIER / CUSTOMER，创建后不可修改 */
        PartyBType partyBType;
        /** 乙方 ID：供应商或客户主档 ID，创建后不可修改 */
        Long partyBId;
        LocalDate signDate;
        LocalDate startDate;
        LocalDate endDate;
        BigDecimal amount;
        String remark;
        EnableEnum status;
        /** 乐观锁版本号：更新必须回传列表/详情拿到的值 */
        Integer version;
        /** 附件：null 不修改，空列表清空 */
        List<Attachment> attachments;
        /** 需要显式置空的实体属性名，如 ["startDate", "amount"] */
        List<String> updateNullFields;

        public ContractService.UpsertReq toReq(WebOperator operator) {
            return ContractService.UpsertReq.builder()
                    .contract(Contract.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .contractType(contractType)
                            .contractNature(contractNature)
                            .originPdfUrl(originPdfUrl)
                            .partyAOrgId(partyAOrgId)
                            .partyBType(partyBType)
                            .partyBId(partyBId)
                            .signDate(signDate)
                            .startDate(startDate)
                            .endDate(endDate)
                            .amount(amount)
                            .remark(remark)
                            .status(status)
                            .version(version)
                            .build())
                    .attachments(attachments)
                    .updateNullFields(updateNullFields)
                    .operator(operator)
                    .build();
        }
    }
}
