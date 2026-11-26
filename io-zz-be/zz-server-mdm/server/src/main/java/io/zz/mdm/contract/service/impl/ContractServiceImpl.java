package io.zz.mdm.contract.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.contract.dao.ContractMapper;
import io.zz.mdm.contract.domain.Contract;
import io.zz.mdm.contract.domain.Contract.ContractNature;
import io.zz.mdm.contract.domain.Contract.ContractType;
import io.zz.mdm.contract.domain.Contract.PartyBType;
import io.zz.mdm.contract.service.BeanConverter;
import io.zz.mdm.contract.service.ContractService;
import io.zz.mdm.customer.dao.CustomerMapper;
import io.zz.mdm.customer.domain.Customer;
import io.zz.mdm.foundation.dao.AttachmentMapper;
import io.zz.mdm.foundation.dao.LogMapper;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Attachment.FileTypeEnum;
import io.zz.mdm.foundation.entity.Log;
import io.zz.mdm.foundation.entity.RefType;
import io.zz.mdm.org.dao.OrgMapper;
import io.zz.mdm.org.domain.Org;
import io.zz.mdm.org.domain.Org.OrgType;
import io.zz.mdm.supplier.dao.SupplierMapper;
import io.zz.mdm.supplier.domain.Supplier;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ContractServiceImpl extends ServiceImpl<ContractMapper, Contract> implements ContractService {

    /** 允许显式置空的属性（与 md_contract 可空列一一对应） */
    private static final Set<String> CONTRACT_NULLABLE_FIELDS = Set.of(
            "signDate", "startDate", "endDate", "amount", "remark", "originPdfUrl");

    /** 变更历史 diff 时忽略的技术字段 */
    private static final Set<String> DIFF_IGNORED_FIELDS = Set.of(
            "id", "version", "tenantId", "feature", "ext",
            "creatorId", "creator", "createTime", "modifierId", "modifier", "modifyTime");

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final OrgMapper orgMapper;
    private final SupplierMapper supplierMapper;
    private final CustomerMapper customerMapper;
    private final AttachmentMapper attachmentMapper;
    private final LogMapper logMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Contract contract = req.getContract();
        Zssert.checkNonNull(contract, "合同不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.check(StringUtils.isNotBlank(contract.getName()), ResultCode.INVALID_PARAMS, "合同名称不能为空");
        contract.setName(contract.getName().trim());
        if (contract.getAmount() != null) {
            Zssert.check(contract.getAmount().compareTo(BigDecimal.ZERO) >= 0,
                    ResultCode.INVALID_PARAMS, "合同金额不能为负数");
        }
        if (StringUtils.isNotBlank(contract.getOriginPdfUrl())) {
            String pdfUrl = contract.getOriginPdfUrl().trim();
            contract.setOriginPdfUrl(pdfUrl);
            Zssert.check(pdfUrl.length() <= 512, ResultCode.INVALID_PARAMS, "原始PDF地址不能超过512字符");
            Zssert.check(pdfUrl.matches("(?i)^.*\\.pdf(?:[?#].*)?$"),
                    ResultCode.INVALID_PARAMS, "原始PDF地址必须指向 PDF 文件");
        } else if (contract.getOriginPdfUrl() != null && contract.getId() != null) {
            // 空串视为清空；updateById 忽略 null，需显式登记到 updateNullFields
            contract.setOriginPdfUrl(null);
            if (req.getUpdateNullFields() == null) {
                req.setUpdateNullFields(new ArrayList<>());
            }
            if (!req.getUpdateNullFields().contains("originPdfUrl")) {
                req.getUpdateNullFields().add("originPdfUrl");
            }
        }
        if (contract.getStartDate() != null && contract.getEndDate() != null) {
            Zssert.check(!contract.getEndDate().isBefore(contract.getStartDate()),
                    ResultCode.INVALID_PARAMS, "到期日期不能早于生效日期");
        }

        ContractDTO exist = contract.getId() == null ? null
                : list(ListReq.builder().id(contract.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(contract.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "合同不存在");

        // 甲乙双方只在创建时确定；更新时不允许变更（前端编辑态同样禁用）
        if (exist == null) {
            validateParties(contract);
        } else {
            Zssert.check(contract.getPartyAOrgId() == null
                            || Objects.equals(contract.getPartyAOrgId(), exist.getPartyAOrgId()),
                    ResultCode.INVALID_PARAMS, "甲方创建后不可修改");
            Zssert.check(contract.getPartyBType() == null
                            || contract.getPartyBType() == exist.getPartyBType(),
                    ResultCode.INVALID_PARAMS, "乙方类型创建后不可修改");
            Zssert.check(contract.getPartyBId() == null
                            || Objects.equals(contract.getPartyBId(), exist.getPartyBId()),
                    ResultCode.INVALID_PARAMS, "乙方创建后不可修改");
        }

        boolean childPayload = req.getAttachments() != null
                || !CollectionUtils.isEmpty(req.getUpdateNullFields());

        ContractDTO before = exist;
        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(contract.getCode())) {
                contract.setCode(seqnoClient.next(Contract.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Contract>lambdaQuery().eq(Contract::getCode, contract.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "合同编码[{}]已存在", contract.getCode());
            if (contract.getStatus() == null) {
                contract.setStatus(EnableEnum.ENABLE);
            }
            if (contract.getContractType() == null) {
                contract.setContractType(ContractType.OTHER);
            }
            if (contract.getContractNature() == null) {
                contract.setContractNature(ContractNature.MASTER);
            }
            contract.setVersion(null);
            contract.setCreator(req.getOperator().getOperatorName());
            contract.setCreatorId(req.getOperator().getOperatorId());
            contract.setModifier(req.getOperator().getOperatorName());
            contract.setModifierId(req.getOperator().getOperatorId());
            try {
                save(contract);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("合同编码[{}]已存在", contract.getCode());
            }
            isChanged = true;
        } else {
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(contract, "id", "version");
            if (nonNullContent || childPayload) {
                Zssert.checkNonNull(contract.getVersion(), ResultCode.INVALID_PARAMS,
                        "更新合同必须携带 version（列表/详情返回的乐观锁版本号）");
                boolean locked = update(Wrappers.<Contract>lambdaUpdate()
                        .eq(Contract::getId, contract.getId())
                        .eq(Contract::getVersion, contract.getVersion())
                        .set(Contract::getVersion, contract.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "合同已被他人修改，请刷新后重试");
            }
            contract.setVersion(null);
            contract.setCode(exist.getCode());
            // 主表不更新身份字段，避免 upsert 把甲方 / 乙方误写空
            contract.setPartyAOrgId(null);
            contract.setPartyBType(null);
            contract.setPartyBId(null);
            contract.setModifier(req.getOperator().getOperatorName());
            contract.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(contract);
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<Contract> nullUpdater = Wrappers.<Contract>update().eq("id", contract.getId());
                req.getUpdateNullFields().forEach(field -> {
                    Zssert.check(CONTRACT_NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Contract.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        List<Attachment> afterAttachments = null;
        if (req.getAttachments() != null) {
            boolean changed = saveAttachments(contract.getId(), req.getAttachments(), req.getOperator(), before);
            afterAttachments = changed || before == null ? req.getAttachments() : before.getAttachments();
            isChanged = changed || isChanged;
        }

        ContractDTO upserted = list(ListReq.builder().id(contract.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            upserted.setAttachments(afterAttachments);
            saveLog(before, upserted, req.getOperator());
        }
        return UpsertDTO.builder().contract(upserted).build();
    }

    /** 创建时校验甲方为启用且公司类型的组织，乙方为启用且类型匹配的供应商 / 客户 */
    private void validateParties(Contract contract) {
        Zssert.checkNonNull(contract.getPartyAOrgId(), ResultCode.INVALID_PARAMS, "甲方组织不能为空");
        Zssert.checkNonNull(contract.getPartyBType(), ResultCode.INVALID_PARAMS, "乙方类型不能为空");
        Zssert.checkNonNull(contract.getPartyBId(), ResultCode.INVALID_PARAMS, "乙方不能为空");

        Org org = orgMapper.selectById(contract.getPartyAOrgId());
        Zssert.checkNonNull(org, ResultCode.INVALID_PARAMS, "甲方组织不存在");
        Zssert.check(org.getOrgType() == OrgType.COMPANY, ResultCode.INVALID_PARAMS, "甲方必须为公司的组织");
        Zssert.check(org.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS, "甲方组织[{}]已禁用", org.getName());

        if (contract.getPartyBType() == PartyBType.SUPPLIER) {
            Supplier supplier = supplierMapper.selectById(contract.getPartyBId());
            Zssert.checkNonNull(supplier, ResultCode.INVALID_PARAMS, "乙方供应商不存在");
            Zssert.check(supplier.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "乙方供应商[{}]已禁用", supplier.getName());
        } else if (contract.getPartyBType() == PartyBType.CUSTOMER) {
            Customer customer = customerMapper.selectById(contract.getPartyBId());
            Zssert.checkNonNull(customer, ResultCode.INVALID_PARAMS, "乙方客户不存在");
            Zssert.check(customer.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "乙方客户[{}]已禁用", customer.getName());
        } else {
            throw ResultCode.INVALID_PARAMS.toException("乙方类型不合法");
        }
    }

    /** 附件全量覆盖：复用 foundation 附件表，refType=CONTRACT；fileType / priority 有默认值 */
    private boolean saveAttachments(Long contractId, List<Attachment> attachments,
                                    WebOperator operator, ContractDTO before) {
        List<Attachment> existing = attachmentMapper.selectList(
                Wrappers.<Attachment>lambdaQuery()
                        .eq(Attachment::getRefType, RefType.CONTRACT)
                        .eq(Attachment::getRefId, contractId).last("limit 10000"));
        if (before != null) {
            before.setAttachments(existing);
        }
        Map<Long, Attachment> existingById = existing.stream()
                .collect(Collectors.toMap(Attachment::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = attachments.stream().map(Attachment::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(Attachment::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        List<Attachment> inserts = new ArrayList<>();
        List<Attachment> updates = new ArrayList<>();
        for (Attachment attachment : attachments) {
            Zssert.checkStringNotEmpty(attachment.getName(), "附件名称不能为空");
            Zssert.checkStringNotEmpty(attachment.getUrl(), "附件地址不能为空");
            Zssert.check(attachment.getName().length() <= 255, ResultCode.INVALID_PARAMS, "附件名称不能超过 255 字符");
            Zssert.check(attachment.getUrl().length() <= 512, ResultCode.INVALID_PARAMS, "附件地址不能超过 512 字符");
            if (attachment.getFileType() == null) {
                attachment.setFileType(FileTypeEnum.IMAGE);
            }
            if (attachment.getPriority() == null) {
                attachment.setPriority(0);
            }
            if (attachment.getId() == null) {
                inserts.add(attachment.toBuilder()
                        .refType(RefType.CONTRACT)
                        .refId(contractId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(attachment.getId()),
                        ResultCode.INVALID_PARAMS, "附件不属于当前合同");
                updates.add(attachment.toBuilder()
                        .refType(RefType.CONTRACT)
                        .refId(contractId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (toDelete.isEmpty() && inserts.isEmpty() && updates.isEmpty()) {
            return false;
        }
        if (!toDelete.isEmpty()) {
            attachmentMapper.deleteBatchIds(toDelete);
        }
        if (!inserts.isEmpty()) {
            attachmentMapper.insert(inserts);
        }
        if (!updates.isEmpty()) {
            attachmentMapper.updateById(updates);
        }
        return true;
    }

    /** 变更历史：仅在发生实际变化时追加，保存人类可读摘要与前后快照 */
    private void saveLog(ContractDTO before, ContractDTO after, WebOperator operator) {
        String summary;
        if (before == null) {
            summary = "创建合同";
        } else {
            Map<?, ?> oldMap = JsonUtil.convert(before, Map.class);
            Map<?, ?> newMap = JsonUtil.convert(after, Map.class);
            String changed = newMap.keySet().stream()
                    .map(String::valueOf)
                    .filter(field -> !DIFF_IGNORED_FIELDS.contains(field))
                    .filter(field -> !Objects.equals(oldMap.get(field), newMap.get(field)))
                    .sorted()
                    .collect(Collectors.joining("、"));
            summary = changed.isEmpty() ? "更新合同" : "更新字段：" + changed;
        }
        logMapper.insert(Log.builder()
                .refType(RefType.CONTRACT)
                .refId(after.getId())
                .action(before == null ? "CREATE" : "UPDATE")
                .summary(summary)
                .oldValue(before == null ? null : JsonUtil.toJsonString(before))
                .newValue(JsonUtil.toJsonString(after))
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .build());
    }

    @Override
    public IPage<ContractDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Contract> wrapper = req.toQueryWrapper();
        IPage<ContractDTO> res = page(PageConverter.toMybatis(req, Contract.class), wrapper)
                .convert(beanConverter::fromContract);
        if (!res.getRecords().isEmpty()) {
            assemble(res.getRecords(), req);
        }
        return res;
    }

    @Override
    public List<ContractDTO> list(ListReq req) {
        QueryWrapper<Contract> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<ContractDTO> list = list(wrapper).stream().map(beanConverter::fromContract).toList();
        assemble(list, req);
        return list;
    }

    /** 甲方 / 乙方编码名称、附件与日志按 ID 批量装配，禁止循环内查库 */
    private void assemble(List<ContractDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> orgIds = records.stream().map(Contract::getPartyAOrgId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Org> orgs = orgIds.isEmpty() ? Map.of() : orgMapper.selectList(
                        Wrappers.<Org>lambdaQuery().in(Org::getId, orgIds).last("limit 10000")).stream()
                .collect(Collectors.toMap(Org::getId, Function.identity(), (a, b) -> a));
        Set<Long> supplierIds = records.stream()
                .filter(e -> e.getPartyBType() == PartyBType.SUPPLIER)
                .map(Contract::getPartyBId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Supplier> suppliers = supplierIds.isEmpty() ? Map.of() : supplierMapper.selectList(
                        Wrappers.<Supplier>lambdaQuery().in(Supplier::getId, supplierIds).last("limit 10000")).stream()
                .collect(Collectors.toMap(Supplier::getId, Function.identity(), (a, b) -> a));
        Set<Long> customerIds = records.stream()
                .filter(e -> e.getPartyBType() == PartyBType.CUSTOMER)
                .map(Contract::getPartyBId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Customer> customers = customerIds.isEmpty() ? Map.of() : customerMapper.selectList(
                        Wrappers.<Customer>lambdaQuery().in(Customer::getId, customerIds).last("limit 10000")).stream()
                .collect(Collectors.toMap(Customer::getId, Function.identity(), (a, b) -> a));

        for (ContractDTO record : records) {
            Org org = orgs.get(record.getPartyAOrgId());
            record.setPartyACode(org == null ? null : org.getCode());
            record.setPartyAName(org == null ? null : org.getName());
            if (record.getPartyBType() == PartyBType.SUPPLIER) {
                Supplier supplier = suppliers.get(record.getPartyBId());
                record.setPartyBCode(supplier == null ? null : supplier.getCode());
                record.setPartyBName(supplier == null ? null : supplier.getName());
            } else if (record.getPartyBType() == PartyBType.CUSTOMER) {
                Customer customer = customers.get(record.getPartyBId());
                record.setPartyBCode(customer == null ? null : customer.getCode());
                record.setPartyBName(customer == null ? null : customer.getName());
            }
        }

        Set<Long> contractIds = records.stream().map(Contract::getId).collect(Collectors.toSet());
        if (Boolean.TRUE.equals(req.getNeedAttachments())) {
            Map<Long, List<Attachment>> attachments = attachmentMapper.selectList(
                            Wrappers.<Attachment>lambdaQuery()
                                    .eq(Attachment::getRefType, RefType.CONTRACT)
                                    .in(Attachment::getRefId, contractIds)
                                    .last("limit 10000")
                                    .orderByAsc(Attachment::getPriority)).stream()
                    .collect(Collectors.groupingBy(Attachment::getRefId));
            records.forEach(e -> e.setAttachments(attachments.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedLogs())) {
            Map<Long, List<Log>> logs = logMapper.selectList(
                            Wrappers.<Log>lambdaQuery()
                                    .eq(Log::getRefType, RefType.CONTRACT)
                                    .in(Log::getRefId, contractIds)
                                    .last("limit 10000")
                                    .orderByDesc(Log::getId)).stream()
                    .collect(Collectors.groupingBy(Log::getRefId));
            records.forEach(e -> e.setLogs(logs.get(e.getId())));
        }
    }
}
