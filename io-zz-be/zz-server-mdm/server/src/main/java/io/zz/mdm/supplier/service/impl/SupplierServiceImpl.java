package io.zz.mdm.supplier.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.foundation.dao.AddressMapper;
import io.zz.mdm.foundation.dao.AttachmentMapper;
import io.zz.mdm.foundation.dao.BankMapper;
import io.zz.mdm.foundation.dao.CategoryMapper;
import io.zz.mdm.foundation.dao.ContactMapper;
import io.zz.mdm.foundation.dao.LogMapper;
import io.zz.mdm.foundation.entity.Address;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Attachment.FileTypeEnum;
import io.zz.mdm.foundation.entity.Bank;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.foundation.entity.Category.CategoryType;
import io.zz.mdm.foundation.entity.Contact;
import io.zz.mdm.foundation.entity.Log;
import io.zz.mdm.foundation.entity.RefType;
import io.zz.mdm.supplier.dao.SupplierMapper;
import io.zz.mdm.supplier.domain.Supplier;
import io.zz.mdm.supplier.domain.Supplier.SupplierType;
import io.zz.mdm.supplier.service.BeanConverter;
import io.zz.mdm.supplier.service.SupplierService;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.mask.MaskType;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.utils.BitMask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
public class SupplierServiceImpl extends ServiceImpl<SupplierMapper, Supplier> implements SupplierService {

    /** 允许显式置空的属性（与 md_supplier 可空列一一对应） */
    private static final Set<String> SUPPLIER_NULLABLE_FIELDS = Set.of("categoryId", "taxNo");

    /** 变更历史 diff 时忽略的技术字段 */
    private static final Set<String> DIFF_IGNORED_FIELDS = Set.of(
            "id", "version", "tenantId", "feature", "ext",
            "creatorId", "creator", "createTime", "modifierId", "modifier", "modifyTime");

    /** 日志快照中的敏感字段及掩码规则（ADR-0006 §5：日志不存明文） */
    private static final Map<String, MaskType> LOG_SENSITIVE_FIELDS = Map.of(
            "taxNo", MaskType.TAXPAYER_NO,
            "phone", MaskType.MOBILE,
            "email", MaskType.EMAIL,
            "accountNo", MaskType.BANK_CARD,
            "contactPhone", MaskType.MOBILE);

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final CategoryMapper categoryMapper;
    private final ContactMapper contactMapper;
    private final BankMapper bankMapper;
    private final AddressMapper addressMapper;
    private final AttachmentMapper attachmentMapper;
    private final LogMapper logMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Supplier supplier = req.getSupplier();
        Zssert.checkNonNull(supplier, "供应商不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.check(StringUtils.isNotBlank(supplier.getName()), ResultCode.INVALID_PARAMS, "供应商名称不能为空");
        supplier.setName(supplier.getName().trim());

        SupplierDTO exist = supplier.getId() == null ? null
                : list(ListReq.builder().id(supplier.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(supplier.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "供应商不存在");

        // tax_no 空串规范化为 NULL；更新场景需通过 updateNullFields 显式置空，否则 updateById 会忽略 null
        if (supplier.getTaxNo() != null && StringUtils.isBlank(supplier.getTaxNo())) {
            supplier.setTaxNo(null);
            if (exist != null) {
                if (req.getUpdateNullFields() == null) {
                    req.setUpdateNullFields(new ArrayList<>());
                }
                if (!req.getUpdateNullFields().contains("taxNo")) {
                    req.getUpdateNullFields().add("taxNo");
                }
            }
        }

        // 税号租户内唯一：加密列走等值条件（拦截器自动加密），先查后插 + 唯一键兜底
        String taxNo = supplier.getTaxNo();
        if (StringUtils.isNotBlank(taxNo) && (exist == null || !Objects.equals(taxNo, exist.getTaxNo()))) {
            Zssert.check(count(Wrappers.<Supplier>lambdaQuery()
                            .eq(Supplier::getTaxNo, taxNo)
                            .ne(exist != null, Supplier::getId, exist == null ? null : exist.getId())) == 0,
                    ResultCode.INVALID_PARAMS, "税号[{}]已存在", taxNo);
        }

        // 分类须存在且启用；显式置空 categoryId 时按「无分类」处理
        boolean clearingCategory = req.getUpdateNullFields() != null
                && req.getUpdateNullFields().contains("categoryId");
        Long effectiveCategoryId = clearingCategory ? null : Optional.ofNullable(supplier.getCategoryId())
                .orElseGet(() -> Optional.ofNullable(exist).map(Supplier::getCategoryId).orElse(null));
        if (effectiveCategoryId != null) {
            Category category = categoryMapper.selectById(effectiveCategoryId);
            Zssert.checkNonNull(category, ResultCode.INVALID_PARAMS, "供应商分类不存在");
            Zssert.check(category.getType() == CategoryType.SUPPLIER,
                    ResultCode.INVALID_PARAMS, "供应商分类不存在");
            Zssert.check(category.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "供应商分类[{}]已禁用", category.getName());
        }

        // 本次请求是否涉及子表或显式置空：决定聚合乐观锁是否抢占
        boolean childPayload = req.getContacts() != null || req.getBanks() != null
                || req.getAddresses() != null || req.getAttachments() != null
                || !CollectionUtils.isEmpty(req.getUpdateNullFields());

        SupplierDTO before = exist;
        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(supplier.getCode())) {
                supplier.setCode(seqnoClient.next(Supplier.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Supplier>lambdaQuery().eq(Supplier::getCode, supplier.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "供应商编码[{}]已存在", supplier.getCode());
            if (supplier.getSupplierType() == null) {
                supplier.setSupplierType(SupplierType.OTHER);
            }
            if (supplier.getStatus() == null) {
                supplier.setStatus(EnableEnum.ENABLE);
            }
            supplier.setVersion(null);
            supplier.setCreator(req.getOperator().getOperatorName());
            supplier.setCreatorId(req.getOperator().getOperatorId());
            supplier.setModifier(req.getOperator().getOperatorName());
            supplier.setModifierId(req.getOperator().getOperatorId());
            try {
                save(supplier);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("供应商编码[{}]或税号已存在", supplier.getCode());
            }
            isChanged = true;
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被视为「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(supplier, "id", "version");
            // 聚合乐观锁：主表字段或任一子表变更都先抢占版本号，在写从表之前拦截并发
            if (nonNullContent || childPayload) {
                Zssert.checkNonNull(supplier.getVersion(), ResultCode.INVALID_PARAMS,
                        "更新供应商必须携带 version（列表/详情返回的乐观锁版本号）");
                boolean locked = update(Wrappers.<Supplier>lambdaUpdate()
                        .eq(Supplier::getId, supplier.getId())
                        .eq(Supplier::getVersion, supplier.getVersion())
                        .set(Supplier::getVersion, supplier.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "供应商已被他人修改，请刷新后重试");
            }
            supplier.setVersion(null);
            supplier.setCode(exist.getCode());
            supplier.setModifier(req.getOperator().getOperatorName());
            supplier.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(supplier);
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<Supplier> nullUpdater = Wrappers.<Supplier>update().eq("id", supplier.getId());
                req.getUpdateNullFields().forEach(field -> {
                    Zssert.check(SUPPLIER_NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Supplier.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        // 子表全量维护：传 null 不改动，传空列表清空；任一侧有增删改都算「实际变更」
        List<Contact> afterContacts = null;
        if (req.getContacts() != null) {
            boolean changed = saveContacts(supplier.getId(), req.getContacts(), req.getOperator(), before);
            afterContacts = changed || before == null ? req.getContacts() : before.getContacts();
            isChanged = changed || isChanged;
        }
        List<Bank> afterBanks = null;
        if (req.getBanks() != null) {
            boolean changed = saveBanks(supplier.getId(), req.getBanks(), req.getOperator(), before);
            afterBanks = changed || before == null ? req.getBanks() : before.getBanks();
            isChanged = changed || isChanged;
        }
        List<Address> afterAddresses = null;
        if (req.getAddresses() != null) {
            boolean changed = saveAddresses(supplier.getId(), req.getAddresses(), req.getOperator(), before);
            afterAddresses = changed || before == null ? req.getAddresses() : before.getAddresses();
            isChanged = changed || isChanged;
        }
        List<Attachment> afterAttachments = null;
        if (req.getAttachments() != null) {
            boolean changed = saveAttachments(supplier.getId(), req.getAttachments(), req.getOperator(), before);
            afterAttachments = changed || before == null ? req.getAttachments() : before.getAttachments();
            isChanged = changed || isChanged;
        }

        // 回查只查主表；子表快照用各子域刚处理过的数据组装，不再为返回体额外装配
        SupplierDTO upserted = list(ListReq.builder().id(supplier.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            upserted.setContacts(afterContacts);
            upserted.setBanks(afterBanks);
            upserted.setAddresses(afterAddresses);
            upserted.setAttachments(afterAttachments);
            saveLog(before, upserted, req.getOperator());
        }
        return UpsertDTO.builder().supplier(upserted).build();
    }

    /** 联系人全量覆盖：复用 foundation 联系人表，refType=SUPPLIER；最多一条主联系人，feature 位 PRIMARY 落库 */
    private boolean saveContacts(Long supplierId, List<Contact> contacts,
                                 WebOperator operator, SupplierDTO before) {
        List<Contact> existing = contactMapper.selectList(Wrappers.<Contact>lambdaQuery()
                .eq(Contact::getRefType, RefType.SUPPLIER)
                .eq(Contact::getRefId, supplierId).last("limit 10000"));
        if (before != null) {
            before.setContacts(existing);
        }
        Map<Long, Contact> existingById = existing.stream()
                .collect(Collectors.toMap(Contact::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = contacts.stream().map(Contact::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(Contact::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        Zssert.check(contacts.stream().filter(c -> Boolean.TRUE.equals(c.getIsPrimary())).count() <= 1,
                ResultCode.INVALID_PARAMS, "一个供应商最多只能有一条主联系人");
        for (Contact contact : contacts) {
            Zssert.checkStringNotEmpty(contact.getName(), ResultCode.INVALID_PARAMS, "联系人姓名不能为空");
            contact.setFeature(BitMask.toggle(null, Contact.Feature.PRIMARY,
                    Boolean.TRUE.equals(contact.getIsPrimary())));
            if (contact.getPriority() == null) {
                contact.setPriority(0);
            }
        }

        boolean changed = !toDelete.isEmpty();
        if (changed) {
            contactMapper.deleteBatchIds(toDelete);
        }
        List<Contact> inserts = new ArrayList<>();
        List<Contact> updates = new ArrayList<>();
        for (Contact contact : contacts) {
            if (contact.getId() == null) {
                inserts.add(contact.toBuilder()
                        .refType(RefType.SUPPLIER)
                        .refId(supplierId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(contact.getId()),
                        ResultCode.INVALID_PARAMS, "联系人不属于当前供应商");
                updates.add(contact.toBuilder()
                        .refType(RefType.SUPPLIER)
                        .refId(supplierId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (!inserts.isEmpty() || !updates.isEmpty()) {
            changed = true;
            if (!inserts.isEmpty()) {
                contactMapper.insert(inserts);
            }
            if (!updates.isEmpty()) {
                contactMapper.updateById(updates);
            }
        }
        return changed;
    }

    /** 银行账户全量覆盖：复用 foundation 银行账户表，refType=SUPPLIER；最多一条默认账户，feature 位 DEFAULT 落库 */
    private boolean saveBanks(Long supplierId, List<Bank> banks,
                              WebOperator operator, SupplierDTO before) {
        List<Bank> existing = bankMapper.selectList(Wrappers.<Bank>lambdaQuery()
                .eq(Bank::getRefType, RefType.SUPPLIER)
                .eq(Bank::getRefId, supplierId).last("limit 10000"));
        if (before != null) {
            before.setBanks(existing);
        }
        Map<Long, Bank> existingById = existing.stream()
                .collect(Collectors.toMap(Bank::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = banks.stream().map(Bank::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(Bank::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        Zssert.check(banks.stream().filter(b -> Boolean.TRUE.equals(b.getIsDefault())).count() <= 1,
                ResultCode.INVALID_PARAMS, "一个供应商最多只能有一条默认账户");
        for (Bank bank : banks) {
            Zssert.checkStringNotEmpty(bank.getAccountNo(), ResultCode.INVALID_PARAMS, "银行账号不能为空");
            if (bank.getAccountType() == null) {
                bank.setAccountType(Bank.AccountType.PUBLIC);
            }
            bank.setFeature(BitMask.toggle(null, Bank.Feature.DEFAULT,
                    Boolean.TRUE.equals(bank.getIsDefault())));
            if (bank.getPriority() == null) {
                bank.setPriority(0);
            }
        }

        boolean changed = !toDelete.isEmpty();
        if (changed) {
            bankMapper.deleteBatchIds(toDelete);
        }
        List<Bank> inserts = new ArrayList<>();
        List<Bank> updates = new ArrayList<>();
        for (Bank bank : banks) {
            if (bank.getId() == null) {
                inserts.add(bank.toBuilder()
                        .refType(RefType.SUPPLIER)
                        .refId(supplierId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(bank.getId()),
                        ResultCode.INVALID_PARAMS, "银行账户不属于当前供应商");
                updates.add(bank.toBuilder()
                        .refType(RefType.SUPPLIER)
                        .refId(supplierId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (!inserts.isEmpty() || !updates.isEmpty()) {
            changed = true;
            if (!inserts.isEmpty()) {
                bankMapper.insert(inserts);
            }
            if (!updates.isEmpty()) {
                bankMapper.updateById(updates);
            }
        }
        return changed;
    }

    /** 地址全量覆盖：复用 foundation 地址表，refType=SUPPLIER；最多一条默认地址，feature 位 DEFAULT 落库 */
    private boolean saveAddresses(Long supplierId, List<Address> addresses,
                                  WebOperator operator, SupplierDTO before) {
        List<Address> existing = addressMapper.selectList(Wrappers.<Address>lambdaQuery()
                .eq(Address::getRefType, RefType.SUPPLIER)
                .eq(Address::getRefId, supplierId).last("limit 10000"));
        if (before != null) {
            before.setAddresses(existing);
        }
        Map<Long, Address> existingById = existing.stream()
                .collect(Collectors.toMap(Address::getId, Function.identity(), (a, b) -> a));
        Set<Long> keepIds = addresses.stream().map(Address::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<Long> toDelete = existing.stream().map(Address::getId)
                .filter(id -> !keepIds.contains(id)).toList();

        Zssert.check(addresses.stream().filter(a -> Boolean.TRUE.equals(a.getIsDefault())).count() <= 1,
                ResultCode.INVALID_PARAMS, "一个供应商最多只能有一条默认地址");
        for (Address address : addresses) {
            Zssert.checkStringNotEmpty(address.getContactName(), ResultCode.INVALID_PARAMS, "联系人不能为空");
            Zssert.checkStringNotEmpty(address.getDetail(), ResultCode.INVALID_PARAMS, "详细地址不能为空");
            address.setFeature(BitMask.toggle(null, Address.Feature.DEFAULT,
                    Boolean.TRUE.equals(address.getIsDefault())));
            if (address.getPriority() == null) {
                address.setPriority(0);
            }
        }

        boolean changed = !toDelete.isEmpty();
        if (changed) {
            addressMapper.deleteBatchIds(toDelete);
        }
        List<Address> inserts = new ArrayList<>();
        List<Address> updates = new ArrayList<>();
        for (Address address : addresses) {
            if (address.getId() == null) {
                inserts.add(address.toBuilder()
                        .refType(RefType.SUPPLIER)
                        .refId(supplierId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(address.getId()),
                        ResultCode.INVALID_PARAMS, "地址不属于当前供应商");
                updates.add(address.toBuilder()
                        .refType(RefType.SUPPLIER)
                        .refId(supplierId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            }
        }
        if (!inserts.isEmpty() || !updates.isEmpty()) {
            changed = true;
            if (!inserts.isEmpty()) {
                addressMapper.insert(inserts);
            }
            if (!updates.isEmpty()) {
                addressMapper.updateById(updates);
            }
        }
        return changed;
    }

    /** 附件全量覆盖：复用 foundation 附件表，refType=SUPPLIER；fileType / priority 有默认值 */
    private boolean saveAttachments(Long supplierId, List<Attachment> attachments,
                                    WebOperator operator, SupplierDTO before) {
        List<Attachment> existing = attachmentMapper.selectList(
                Wrappers.<Attachment>lambdaQuery()
                        .eq(Attachment::getRefType, RefType.SUPPLIER)
                        .eq(Attachment::getRefId, supplierId).last("limit 10000"));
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
                        .refType(RefType.SUPPLIER)
                        .refId(supplierId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(attachment.getId()),
                        ResultCode.INVALID_PARAMS, "附件不属于当前供应商");
                updates.add(attachment.toBuilder()
                        .refType(RefType.SUPPLIER)
                        .refId(supplierId)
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

    /** 变更历史：人类可读摘要 + 前后快照；快照中敏感字段按 MaskType 掩码后再序列化 */
    private void saveLog(SupplierDTO before, SupplierDTO after, WebOperator operator) {
        String summary;
        if (before == null) {
            summary = "创建供应商";
        } else {
            Map<?, ?> oldMap = JsonUtil.convert(before, Map.class);
            Map<?, ?> newMap = JsonUtil.convert(after, Map.class);
            String changed = newMap.keySet().stream()
                    .map(String::valueOf)
                    .filter(field -> !DIFF_IGNORED_FIELDS.contains(field))
                    .filter(field -> !Objects.equals(oldMap.get(field), newMap.get(field)))
                    .sorted()
                    .collect(Collectors.joining("、"));
            summary = changed.isEmpty() ? "更新供应商" : "更新字段：" + changed;
        }
        logMapper.insert(Log.builder()
                .refType(RefType.SUPPLIER)
                .refId(after.getId())
                .action(before == null ? "CREATE" : "UPDATE")
                .summary(summary)
                .oldValue(toMaskedJson(before))
                .newValue(toMaskedJson(after))
                .creator(operator.getOperatorName())
                .creatorId(operator.getOperatorId())
                .build());
    }

    /** 深拷贝为 Map 树后递归掩码，避免污染返回给前端的 DTO */
    private String toMaskedJson(SupplierDTO dto) {
        if (dto == null) {
            return null;
        }
        Object tree = JsonUtil.convert(dto, Object.class);
        maskSensitive(tree);
        return JsonUtil.toJsonString(tree);
    }

    @SuppressWarnings("unchecked")
    private void maskSensitive(Object node) {
        if (node instanceof Map<?, ?> rawMap) {
            Map<String, Object> map = (Map<String, Object>) rawMap;
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                MaskType maskType = LOG_SENSITIVE_FIELDS.get(entry.getKey());
                if (maskType != null && entry.getValue() instanceof String raw && !raw.isEmpty()) {
                    map.put(entry.getKey(), maskType.mask(raw).getMasked());
                } else {
                    maskSensitive(entry.getValue());
                }
            }
        } else if (node instanceof Iterable<?> iterable) {
            iterable.forEach(this::maskSensitive);
        }
    }

    @Override
    public IPage<SupplierDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Supplier> wrapper = req.toQueryWrapper();
        IPage<SupplierDTO> res = page(PageConverter.toMybatis(req, Supplier.class), wrapper)
                .convert(beanConverter::fromSupplier);
        if (!res.getRecords().isEmpty()) {
            assemble(res.getRecords(), req);
        }
        return res;
    }

    @Override
    public List<SupplierDTO> list(ListReq req) {
        QueryWrapper<Supplier> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<SupplierDTO> list = list(wrapper).stream().map(beanConverter::fromSupplier).toList();
        assemble(list, req);
        return list;
    }

    /** 联系人 / 银行账户 / 地址 / 附件 / 日志按 refType=SUPPLIER + refId 批量装配，禁止循环内查库 */
    private void assemble(List<SupplierDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> supplierIds = records.stream().map(Supplier::getId).collect(Collectors.toSet());
        if (Boolean.TRUE.equals(req.getNeedContacts())) {
            Map<Long, List<Contact>> contacts = contactMapper.selectList(
                            Wrappers.<Contact>lambdaQuery()
                                    .eq(Contact::getRefType, RefType.SUPPLIER)
                                    .in(Contact::getRefId, supplierIds)
                                    .last("limit 10000")
                                    .orderByAsc(Contact::getPriority)).stream()
                    .collect(Collectors.groupingBy(Contact::getRefId));
            records.forEach(e -> e.setContacts(contacts.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedBanks())) {
            Map<Long, List<Bank>> banks = bankMapper.selectList(
                            Wrappers.<Bank>lambdaQuery()
                                    .eq(Bank::getRefType, RefType.SUPPLIER)
                                    .in(Bank::getRefId, supplierIds)
                                    .last("limit 10000")
                                    .orderByAsc(Bank::getPriority)).stream()
                    .collect(Collectors.groupingBy(Bank::getRefId));
            records.forEach(e -> e.setBanks(banks.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedAddresses())) {
            Map<Long, List<Address>> addresses = addressMapper.selectList(
                            Wrappers.<Address>lambdaQuery()
                                    .eq(Address::getRefType, RefType.SUPPLIER)
                                    .in(Address::getRefId, supplierIds)
                                    .last("limit 10000")
                                    .orderByAsc(Address::getPriority)).stream()
                    .collect(Collectors.groupingBy(Address::getRefId));
            records.forEach(e -> e.setAddresses(addresses.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedAttachments())) {
            Map<Long, List<Attachment>> attachments = attachmentMapper.selectList(
                            Wrappers.<Attachment>lambdaQuery()
                                    .eq(Attachment::getRefType, RefType.SUPPLIER)
                                    .in(Attachment::getRefId, supplierIds)
                                    .last("limit 10000")
                                    .orderByAsc(Attachment::getPriority)).stream()
                    .collect(Collectors.groupingBy(Attachment::getRefId));
            records.forEach(e -> e.setAttachments(attachments.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedLogs())) {
            Map<Long, List<Log>> logs = logMapper.selectList(
                            Wrappers.<Log>lambdaQuery()
                                    .eq(Log::getRefType, RefType.SUPPLIER)
                                    .in(Log::getRefId, supplierIds)
                                    .last("limit 10000")
                                    .orderByDesc(Log::getId)).stream()
                    .collect(Collectors.groupingBy(Log::getRefId));
            records.forEach(e -> e.setLogs(logs.get(e.getId())));
        }
    }
}
