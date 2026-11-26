package io.zz.mdm.store.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.foundation.dao.AddressMapper;
import io.zz.mdm.foundation.dao.AttachmentMapper;
import io.zz.mdm.foundation.dao.CategoryMapper;
import io.zz.mdm.foundation.dao.ContactMapper;
import io.zz.mdm.foundation.dao.LogMapper;
import io.zz.mdm.foundation.entity.Address;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Attachment.FileTypeEnum;
import io.zz.mdm.foundation.entity.Category;
import io.zz.mdm.foundation.entity.Category.CategoryType;
import io.zz.mdm.foundation.entity.Contact;
import io.zz.mdm.foundation.entity.Log;
import io.zz.mdm.foundation.entity.RefType;
import io.zz.mdm.store.dao.StoreMapper;
import io.zz.mdm.store.domain.Store;
import io.zz.mdm.store.domain.Store.StoreType;
import io.zz.mdm.store.domain.config.IStoreConfig;
import io.zz.mdm.store.service.BeanConverter;
import io.zz.mdm.store.service.StoreService;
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
public class StoreServiceImpl extends ServiceImpl<StoreMapper, Store> implements StoreService {

    /** 允许显式置空的属性（与 md_store 可空列一一对应） */
    private static final Set<String> STORE_NULLABLE_FIELDS = Set.of(
            "categoryId", "phone", "shortName", "address", "remark");

    /** 变更历史 diff 时忽略的技术字段 */
    private static final Set<String> DIFF_IGNORED_FIELDS = Set.of(
            "id", "version", "tenantId", "feature", "ext", "config",
            "creatorId", "creator", "createTime", "modifierId", "modifier", "modifyTime");

    /** 日志快照中的敏感字段及掩码规则（日志不存明文） */
    private static final Map<String, MaskType> LOG_SENSITIVE_FIELDS = Map.of(
            "phone", MaskType.MOBILE,
            "email", MaskType.EMAIL,
            "contactPhone", MaskType.MOBILE);

    private final BeanConverter beanConverter;
    private final SeqnoClient seqnoClient;
    private final CategoryMapper categoryMapper;
    private final ContactMapper contactMapper;
    private final AddressMapper addressMapper;
    private final AttachmentMapper attachmentMapper;
    private final LogMapper logMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Store store = req.getStore();
        Zssert.checkNonNull(store, "店铺不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.check(StringUtils.isNotBlank(store.getName()), ResultCode.INVALID_PARAMS, "店铺名称不能为空");
        store.setName(store.getName().trim());

        StoreDTO exist = store.getId() == null ? null
                : list(ListReq.builder().id(store.getId()).build()).stream().findFirst().orElse(null);
        Zssert.check(store.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "店铺不存在");

        // phone 空串规范化为 NULL；更新场景需通过 updateNullFields 显式置空，否则 updateById 会忽略 null
        if (store.getPhone() != null && StringUtils.isBlank(store.getPhone())) {
            store.setPhone(null);
            if (exist != null) {
                if (req.getUpdateNullFields() == null) {
                    req.setUpdateNullFields(new ArrayList<>());
                }
                if (!req.getUpdateNullFields().contains("phone")) {
                    req.getUpdateNullFields().add("phone");
                }
            }
        }

        // 分类须存在且启用；显式置空 categoryId 时按「无分类」处理
        boolean clearingCategory = req.getUpdateNullFields() != null
                && req.getUpdateNullFields().contains("categoryId");
        Long effectiveCategoryId = clearingCategory ? null : Optional.ofNullable(store.getCategoryId())
                .orElseGet(() -> Optional.ofNullable(exist).map(Store::getCategoryId).orElse(null));
        if (effectiveCategoryId != null) {
            Category category = categoryMapper.selectById(effectiveCategoryId);
            Zssert.checkNonNull(category, ResultCode.INVALID_PARAMS, "店铺分类不存在");
            Zssert.check(category.getType() == CategoryType.STORE,
                    ResultCode.INVALID_PARAMS, "店铺分类不存在");
            Zssert.check(category.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "店铺分类[{}]已禁用", category.getName());
        }

        // 店铺类型决定 config 结构，创建后不可修改；更新未传类型时沿用库中值
        StoreType effectiveStoreType = store.getStoreType() != null ? store.getStoreType()
                : (exist == null ? StoreType.OFFLINE : exist.getStoreType());
        if (exist == null) {
            store.setStoreType(effectiveStoreType);
        } else {
            Zssert.check(store.getStoreType() == null || store.getStoreType() == exist.getStoreType(),
                    ResultCode.INVALID_PARAMS, "店铺类型创建后不可修改");
        }
        checkConfig(store, exist, effectiveStoreType);

        // 本次请求是否涉及子表或显式置空：决定聚合乐观锁是否抢占
        boolean childPayload = req.getContacts() != null || req.getAddresses() != null
                || req.getAttachments() != null || !CollectionUtils.isEmpty(req.getUpdateNullFields());

        StoreDTO before = exist;
        boolean isChanged;
        if (exist == null) {
            if (StringUtils.isBlank(store.getCode())) {
                store.setCode(seqnoClient.next(Store.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Store>lambdaQuery().eq(Store::getCode, store.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "店铺编码[{}]已存在", store.getCode());
            if (store.getStatus() == null) {
                store.setStatus(EnableEnum.ENABLE);
            }
            store.setVersion(null);
            store.setCreator(req.getOperator().getOperatorName());
            store.setCreatorId(req.getOperator().getOperatorId());
            store.setModifier(req.getOperator().getOperatorName());
            store.setModifierId(req.getOperator().getOperatorId());
            try {
                save(store);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("店铺编码[{}]已存在", store.getCode());
            }
            isChanged = true;
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被视为「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(store, "id", "version");
            // 聚合乐观锁：主表字段或任一子表变更都先抢占版本号，在写从表之前拦截并发
            if (nonNullContent || childPayload) {
                Zssert.checkNonNull(store.getVersion(), ResultCode.INVALID_PARAMS,
                        "更新店铺必须携带 version（列表/详情返回的乐观锁版本号）");
                boolean locked = update(Wrappers.<Store>lambdaUpdate()
                        .eq(Store::getId, store.getId())
                        .eq(Store::getVersion, store.getVersion())
                        .set(Store::getVersion, store.getVersion() + 1));
                Zssert.check(locked, ResultCode.INVALID_PARAMS, "店铺已被他人修改，请刷新后重试");
            }
            store.setVersion(null);
            store.setCode(exist.getCode());
            store.setModifier(req.getOperator().getOperatorName());
            store.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(store);
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<Store> nullUpdater = Wrappers.<Store>update().eq("id", store.getId());
                req.getUpdateNullFields().forEach(field -> {
                    Zssert.check(STORE_NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Store.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        // 子表全量维护：传 null 不改动，传空列表清空；任一侧有增删改都算「实际变更」
        List<Contact> afterContacts = null;
        if (req.getContacts() != null) {
            boolean changed = saveContacts(store.getId(), req.getContacts(), req.getOperator(), before);
            afterContacts = changed || before == null ? req.getContacts() : before.getContacts();
            isChanged = changed || isChanged;
        }
        List<Address> afterAddresses = null;
        if (req.getAddresses() != null) {
            boolean changed = saveAddresses(store.getId(), req.getAddresses(), req.getOperator(), before);
            afterAddresses = changed || before == null ? req.getAddresses() : before.getAddresses();
            isChanged = changed || isChanged;
        }
        List<Attachment> afterAttachments = null;
        if (req.getAttachments() != null) {
            boolean changed = saveAttachments(store.getId(), req.getAttachments(), req.getOperator(), before);
            afterAttachments = changed || before == null ? req.getAttachments() : before.getAttachments();
            isChanged = changed || isChanged;
        }

        // 回查只查主表；子表快照用各子域刚处理过的数据组装，不再为返回体额外装配
        StoreDTO upserted = list(ListReq.builder().id(store.getId()).build()).stream().findFirst()
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            upserted.setContacts(afterContacts);
            upserted.setAddresses(afterAddresses);
            upserted.setAttachments(afterAttachments);
            saveLog(before, upserted, req.getOperator());
        }
        return UpsertDTO.builder().store(upserted).build();
    }

    /**
     * 店铺参数校验：按 storeType 把 config JSON 反序列化成对应参数类，再调用其 check()。
     * 更新未传 config 时沿用库中值；虚拟店铺暂无专属参数，允许为空。
     */
    private void checkConfig(Store store, StoreDTO exist, StoreType type) {
        if (type == null || type == StoreType.VIRTUAL) {
            return;
        }
        if (store.getConfig() == null && exist != null) {
            return;
        }
        Zssert.checkNonNull(store.getConfig(), ResultCode.INVALID_PARAMS, "店铺参数不能为空");
        IStoreConfig config;
        try {
            config = JsonUtil.convert(store.getConfig(), type.getConfigClass());
        } catch (Exception e) {
            throw ResultCode.INVALID_PARAMS.toException("店铺参数格式错误");
        }
        Zssert.checkNonNull(config, ResultCode.INVALID_PARAMS, "店铺参数不能为空");
        config.check();
    }

    /** 联系人全量覆盖：复用 foundation 联系人表，refType=STORE；最多一条主联系人，feature 位 PRIMARY 落库 */
    private boolean saveContacts(Long storeId, List<Contact> contacts,
                                 WebOperator operator, StoreDTO before) {
        List<Contact> existing = contactMapper.selectList(Wrappers.<Contact>lambdaQuery()
                .eq(Contact::getRefType, RefType.STORE)
                .eq(Contact::getRefId, storeId).last("limit 10000"));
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
                ResultCode.INVALID_PARAMS, "一个店铺最多只能有一条主联系人");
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
                        .refType(RefType.STORE)
                        .refId(storeId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(contact.getId()),
                        ResultCode.INVALID_PARAMS, "联系人不属于当前店铺");
                updates.add(contact.toBuilder()
                        .refType(RefType.STORE)
                        .refId(storeId)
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

    /** 地址全量覆盖：复用 foundation 地址表，refType=STORE；最多一条默认地址，feature 位 DEFAULT 落库 */
    private boolean saveAddresses(Long storeId, List<Address> addresses,
                                  WebOperator operator, StoreDTO before) {
        List<Address> existing = addressMapper.selectList(Wrappers.<Address>lambdaQuery()
                .eq(Address::getRefType, RefType.STORE)
                .eq(Address::getRefId, storeId).last("limit 10000"));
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
                ResultCode.INVALID_PARAMS, "一个店铺最多只能有一条默认地址");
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
                        .refType(RefType.STORE)
                        .refId(storeId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(address.getId()),
                        ResultCode.INVALID_PARAMS, "地址不属于当前店铺");
                updates.add(address.toBuilder()
                        .refType(RefType.STORE)
                        .refId(storeId)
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

    /** 附件全量覆盖：复用 foundation 附件表，refType=STORE；fileType / priority 有默认值 */
    private boolean saveAttachments(Long storeId, List<Attachment> attachments,
                                    WebOperator operator, StoreDTO before) {
        List<Attachment> existing = attachmentMapper.selectList(
                Wrappers.<Attachment>lambdaQuery()
                        .eq(Attachment::getRefType, RefType.STORE)
                        .eq(Attachment::getRefId, storeId).last("limit 10000"));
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
                        .refType(RefType.STORE)
                        .refId(storeId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build());
            } else {
                Zssert.check(existingById.containsKey(attachment.getId()),
                        ResultCode.INVALID_PARAMS, "附件不属于当前店铺");
                updates.add(attachment.toBuilder()
                        .refType(RefType.STORE)
                        .refId(storeId)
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
    private void saveLog(StoreDTO before, StoreDTO after, WebOperator operator) {
        String summary;
        if (before == null) {
            summary = "创建店铺";
        } else {
            Map<?, ?> oldMap = JsonUtil.convert(before, Map.class);
            Map<?, ?> newMap = JsonUtil.convert(after, Map.class);
            String changed = newMap.keySet().stream()
                    .map(String::valueOf)
                    .filter(field -> !DIFF_IGNORED_FIELDS.contains(field))
                    .filter(field -> !Objects.equals(oldMap.get(field), newMap.get(field)))
                    .sorted()
                    .collect(Collectors.joining("、"));
            summary = changed.isEmpty() ? "更新店铺" : "更新字段：" + changed;
        }
        logMapper.insert(Log.builder()
                .refType(RefType.STORE)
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
    private String toMaskedJson(StoreDTO dto) {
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
    public IPage<StoreDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Store> wrapper = req.toQueryWrapper();
        IPage<StoreDTO> res = page(PageConverter.toMybatis(req, Store.class), wrapper)
                .convert(beanConverter::fromStore);
        if (!res.getRecords().isEmpty()) {
            assemble(res.getRecords(), req);
        }
        return res;
    }

    @Override
    public List<StoreDTO> list(ListReq req) {
        QueryWrapper<Store> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        List<StoreDTO> list = list(wrapper).stream().map(beanConverter::fromStore).toList();
        assemble(list, req);
        return list;
    }

    /** 联系人 / 地址 / 附件 / 日志按 refType=STORE + refId 批量装配，禁止循环内查库 */
    private void assemble(List<StoreDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> storeIds = records.stream().map(Store::getId).collect(Collectors.toSet());
        if (Boolean.TRUE.equals(req.getNeedContacts())) {
            Map<Long, List<Contact>> contacts = contactMapper.selectList(
                            Wrappers.<Contact>lambdaQuery()
                                    .eq(Contact::getRefType, RefType.STORE)
                                    .in(Contact::getRefId, storeIds)
                                    .last("limit 10000")
                                    .orderByAsc(Contact::getPriority)).stream()
                    .collect(Collectors.groupingBy(Contact::getRefId));
            records.forEach(e -> e.setContacts(contacts.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedAddresses())) {
            Map<Long, List<Address>> addresses = addressMapper.selectList(
                            Wrappers.<Address>lambdaQuery()
                                    .eq(Address::getRefType, RefType.STORE)
                                    .in(Address::getRefId, storeIds)
                                    .last("limit 10000")
                                    .orderByAsc(Address::getPriority)).stream()
                    .collect(Collectors.groupingBy(Address::getRefId));
            records.forEach(e -> e.setAddresses(addresses.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedAttachments())) {
            Map<Long, List<Attachment>> attachments = attachmentMapper.selectList(
                            Wrappers.<Attachment>lambdaQuery()
                                    .eq(Attachment::getRefType, RefType.STORE)
                                    .in(Attachment::getRefId, storeIds)
                                    .last("limit 10000")
                                    .orderByAsc(Attachment::getPriority)).stream()
                    .collect(Collectors.groupingBy(Attachment::getRefId));
            records.forEach(e -> e.setAttachments(attachments.get(e.getId())));
        }
        if (Boolean.TRUE.equals(req.getNeedLogs())) {
            Map<Long, List<Log>> logs = logMapper.selectList(
                            Wrappers.<Log>lambdaQuery()
                                    .eq(Log::getRefType, RefType.STORE)
                                    .in(Log::getRefId, storeIds)
                                    .last("limit 10000")
                                    .orderByDesc(Log::getId)).stream()
                    .collect(Collectors.groupingBy(Log::getRefId));
            records.forEach(e -> e.setLogs(logs.get(e.getId())));
        }
    }
}
