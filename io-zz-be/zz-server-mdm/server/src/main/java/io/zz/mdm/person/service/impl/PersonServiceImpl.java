package io.zz.mdm.person.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.org.dao.OrgMapper;
import io.zz.mdm.org.dao.PostMapper;
import io.zz.mdm.org.domain.Org;
import io.zz.mdm.org.domain.Post;
import io.zz.mdm.person.dao.PersonMapper;
import io.zz.mdm.person.dao.PersonOrgMapper;
import io.zz.mdm.person.dao.PersonPostMapper;
import io.zz.mdm.person.domain.Person;
import io.zz.mdm.person.domain.Person.IdTypeEnum;
import io.zz.mdm.person.domain.PersonOrg;
import io.zz.mdm.person.domain.PersonPost;
import io.zz.mdm.person.event.inner.PersonEventCode;
import io.zz.mdm.person.event.inner.payload.PersonUpsertedPayload;
import io.zz.mdm.person.service.BeanConverter;
import io.zz.mdm.person.service.PersonService;
import io.zz.support.common.cloud.SeqnoClient;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PersonServiceImpl extends ServiceImpl<PersonMapper, Person> implements PersonService {

    /** 允许通过 updateNullFields 显式置空的实体属性名（组织 / 岗位清空走各自的空数组） */
    private static final Set<String> NULLABLE_FIELDS = Set.of(
            "birthday", "mobile", "email", "idNo", "remark");

    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;
    private final SeqnoClient seqnoClient;
    private final OrgMapper orgMapper;
    private final PostMapper postMapper;
    private final PersonOrgMapper personOrgMapper;
    private final PersonPostMapper personPostMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Person person = req.getPerson();
        Zssert.checkNonNull(person, "人员信息不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        // 支持按需更新单个字段（资料更新 Processor 只传变更列），姓名在新增分支统一校验
        if (person.getName() != null) {
            Zssert.checkStringNotEmpty(person.getName(), "人员姓名不能为空");
        }
        if (person.getBirthday() != null) {
            Zssert.check(!person.getBirthday().isAfter(LocalDate.now()), ResultCode.INVALID_PARAMS,
                    "出生日期不能晚于今天");
        }

        PersonDTO exist = Optional.ofNullable(person.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (person.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "人员不存在");
        }

        // 空白可选值归一化为 NULL；编辑时通过 updateNullFields 显式置空（updateById 默认忽略 NULL）
        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        req.setUpdateNullFields(nullFields);
        if (exist != null) {
            normalizeBlank(person.getMobile(), "mobile", nullFields);
            normalizeBlank(person.getEmail(), "email", nullFields);
            normalizeBlank(person.getIdNo(), "idNo", nullFields);
            normalizeBlank(person.getRemark(), "remark", nullFields);
        }
        if (StringUtils.isBlank(person.getMobile())) person.setMobile(null);
        if (StringUtils.isBlank(person.getEmail())) person.setEmail(null);
        if (StringUtils.isBlank(person.getIdNo())) person.setIdNo(null);
        if (StringUtils.isBlank(person.getRemark())) person.setRemark(null);

        boolean isChanged;
        if (exist == null) {
            Zssert.checkStringNotEmpty(person.getName(), "人员姓名不能为空");
            if (StringUtils.isBlank(person.getCode())) {
                person.setCode(seqnoClient.next(Person.SEQNO_SCENE));
            }
            Zssert.check(count(Wrappers.<Person>lambdaQuery().eq(Person::getCode, person.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "人员编码[{}]已存在", person.getCode());
            if (person.getGender() == null) person.setGender(GenderEnum.OTHER);
            if (person.getIdType() == null) person.setIdType(IdTypeEnum.ID_CARD);
            if (person.getStatus() == null) person.setStatus(EnableEnum.ENABLE);
            person.setCreator(req.getOperator().getOperatorName());
            person.setCreatorId(req.getOperator().getOperatorId());
            person.setModifier(req.getOperator().getOperatorName());
            person.setModifierId(req.getOperator().getOperatorId());
            try {
                save(person);
            } catch (DuplicateKeyException e) {
                // 并发下「先查后插」拦不住重码，唯一键异常统一翻译成参数错误
                throw ResultCode.INVALID_PARAMS.toException("人员编码[{}]已存在", person.getCode());
            }
            isChanged = true;
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被当成「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(person, "id");
            person.setCode(exist.getCode());
            person.setModifier(req.getOperator().getOperatorName());
            person.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(person);
            if (!nullFields.isEmpty()) {
                UpdateWrapper<Person> nullUpdater = Wrappers.<Person>update().eq("id", person.getId())
                        .set("modifier", req.getOperator().getOperatorName())
                        .set("modifier_id", req.getOperator().getOperatorId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Person.class, field), null);
                });
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        // 多组织 / 多岗位关联：null 不改、空列表清空、传入列表全量覆盖
        isChanged = saveOrgs(person.getId(), req.getOrgIds(), req.getOperator()) || isChanged;
        isChanged = savePosts(person.getId(), req.getPostIds(), req.getOperator()) || isChanged;

        PersonDTO upserted = list(ListReq.builder().id(person.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(PersonEventCode.PERSON_UPSERTED,
                    PersonUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .build());
        }
        return UpsertDTO.builder().person(upserted).build();
    }

    /** 空白值登记到置空列表（仅编辑态调用） */
    private void normalizeBlank(String value, String field, List<String> nullFields) {
        if (StringUtils.isBlank(value) && !nullFields.contains(field)) {
            nullFields.add(field);
        }
    }

    /** 组织关联全量覆盖；返回本次是否发生语义变更（按 priority 比较 ID 序列） */
    private boolean saveOrgs(Long personId, List<Long> orgIds, WebOperator operator) {
        if (orgIds == null) return false;
        Set<Long> ids = orgIds.stream().filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (!ids.isEmpty()) {
            long valid = orgMapper.selectCount(Wrappers.<Org>lambdaQuery()
                    .in(Org::getId, ids).eq(Org::getStatus, EnableEnum.ENABLE));
            Zssert.check(valid == ids.size(), ResultCode.INVALID_PARAMS, "组织不存在或已禁用");
        }
        List<Long> currentIds = personOrgMapper.selectList(Wrappers.<PersonOrg>lambdaQuery()
                        .eq(PersonOrg::getPersonId, personId)).stream()
                .sorted(Comparator.comparingInt((PersonOrg e) -> Optional.ofNullable(e.getPriority()).orElse(0))
                        .thenComparing(PersonOrg::getId))
                .map(PersonOrg::getOrgId)
                .toList();
        boolean changed = !currentIds.equals(new ArrayList<>(ids));
        personOrgMapper.delete(Wrappers.<PersonOrg>lambdaQuery().eq(PersonOrg::getPersonId, personId));
        int priority = 0;
        for (Long orgId : ids) {
            personOrgMapper.insert(PersonOrg.builder()
                    .personId(personId).orgId(orgId).priority(priority++)
                    .creator(operator.getOperatorName()).creatorId(operator.getOperatorId())
                    .modifier(operator.getOperatorName()).modifierId(operator.getOperatorId())
                    .build());
        }
        return changed;
    }

    /** 岗位关联全量覆盖；返回本次是否发生语义变更（按 priority 比较 ID 序列） */
    private boolean savePosts(Long personId, List<Long> postIds, WebOperator operator) {
        if (postIds == null) return false;
        Set<Long> ids = postIds.stream().filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (!ids.isEmpty()) {
            long valid = postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                    .in(Post::getId, ids).eq(Post::getStatus, EnableEnum.ENABLE));
            Zssert.check(valid == ids.size(), ResultCode.INVALID_PARAMS, "岗位不存在或已禁用");
        }
        List<Long> currentIds = personPostMapper.selectList(Wrappers.<PersonPost>lambdaQuery()
                        .eq(PersonPost::getPersonId, personId)).stream()
                .sorted(Comparator.comparingInt((PersonPost e) -> Optional.ofNullable(e.getPriority()).orElse(0))
                        .thenComparing(PersonPost::getId))
                .map(PersonPost::getPostId)
                .toList();
        boolean changed = !currentIds.equals(new ArrayList<>(ids));
        personPostMapper.delete(Wrappers.<PersonPost>lambdaQuery().eq(PersonPost::getPersonId, personId));
        int priority = 0;
        for (Long postId : ids) {
            personPostMapper.insert(PersonPost.builder()
                    .personId(personId).postId(postId).priority(priority++)
                    .creator(operator.getOperatorName()).creatorId(operator.getOperatorId())
                    .modifier(operator.getOperatorName()).modifierId(operator.getOperatorId())
                    .build());
        }
        return changed;
    }

    @Override
    public IPage<PersonDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        IPage<PersonDTO> result = page(PageConverter.toMybatis(req, Person.class), buildWrapper(req))
                .convert(beanConverter::fromPerson);
        assemble(result.getRecords());
        return result;
    }

    @Override
    public List<PersonDTO> list(ListReq req) {
        QueryWrapper<Person> wrapper = buildWrapper(req)
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<PersonDTO> records = list(wrapper).stream().map(beanConverter::fromPerson).toList();
        assemble(records);
        return records;
    }

    /** 关联筛选：先按租户内存在的 org/post 收敛引用 ID，再经关联表反查人员 ID */
    private QueryWrapper<Person> buildWrapper(ListReq req) {
        QueryWrapper<Person> wrapper = req.toQueryWrapper();
        applyRefFilter(wrapper, req.getOrgIds(), orgMapper, Org::getId,
                personOrgMapper, "org_id", PersonOrg::getPersonId);
        applyRefFilter(wrapper, req.getPostIds(), postMapper, Post::getId,
                personPostMapper, "post_id", PersonPost::getPersonId);
        return wrapper;
    }

    private <R, L> void applyRefFilter(QueryWrapper<Person> wrapper, Set<Long> refIds,
                                       BaseMapper<R> refMapper, SFunction<R, Long> refIdFn,
                                       BaseMapper<L> linkMapper, String linkRefColumn,
                                       SFunction<L, Long> linkPersonFn) {
        if (CollectionUtils.isEmpty(refIds)) return;
        // 引用主表带 tenant_id，TenantHandler 自动隔离，先剔除其它租户 / 不存在的 ID
        List<Long> validRefIds = refMapper.selectList(Wrappers.<R>lambdaQuery()
                        .in(refIdFn, refIds).select(refIdFn).last("limit 10000"))
                .stream().map(refIdFn).toList();
        if (validRefIds.isEmpty()) {
            wrapper.lambda().in(Person::getId, Collections.singletonList(-1L));
            return;
        }
        List<Long> personIds = linkMapper.selectList(Wrappers.<L>query()
                        .select("person_id").in(linkRefColumn, validRefIds).last("limit 10000"))
                .stream().map(linkPersonFn).filter(Objects::nonNull).distinct().toList();
        wrapper.lambda().in(Person::getId, personIds.isEmpty() ? Collections.singletonList(-1L) : personIds);
    }

    /** 批量装配组织 / 岗位（不逐行查库，按 priority 升序） */
    private void assemble(List<PersonDTO> records) {
        if (CollectionUtils.isEmpty(records)) return;
        Set<Long> personIds = records.stream().map(Person::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (personIds.isEmpty()) return;

        List<PersonOrg> orgLinks = personOrgMapper.selectList(Wrappers.<PersonOrg>lambdaQuery()
                .in(PersonOrg::getPersonId, personIds).last("limit 10000"));
        List<PersonPost> postLinks = personPostMapper.selectList(Wrappers.<PersonPost>lambdaQuery()
                .in(PersonPost::getPersonId, personIds).last("limit 10000"));

        Map<Long, List<Org>> orgsGrouped = new HashMap<>();
        if (!orgLinks.isEmpty()) {
            Map<Long, Org> orgMap = orgMapper.selectList(Wrappers.<Org>lambdaQuery()
                            .in(Org::getId, orgLinks.stream().map(PersonOrg::getOrgId).distinct().toList())
                            .last("limit 10000")).stream()
                    .collect(Collectors.toMap(Org::getId, org -> org, (a, b) -> a));
            orgLinks.stream().sorted(Comparator.comparingInt(
                            link -> Optional.ofNullable(link.getPriority()).orElse(0)))
                    .forEach(link -> {
                        Org org = orgMap.get(link.getOrgId());
                        if (org != null) {
                            orgsGrouped.computeIfAbsent(link.getPersonId(), k -> new ArrayList<>()).add(org);
                        }
                    });
        }

        Map<Long, List<Post>> postsGrouped = new HashMap<>();
        if (!postLinks.isEmpty()) {
            Map<Long, Post> postMap = postMapper.selectList(Wrappers.<Post>lambdaQuery()
                            .in(Post::getId, postLinks.stream().map(PersonPost::getPostId).distinct().toList())
                            .last("limit 10000")).stream()
                    .collect(Collectors.toMap(Post::getId, post -> post, (a, b) -> a));
            postLinks.stream().sorted(Comparator.comparingInt(
                            link -> Optional.ofNullable(link.getPriority()).orElse(0)))
                    .forEach(link -> {
                        Post post = postMap.get(link.getPostId());
                        if (post != null) {
                            postsGrouped.computeIfAbsent(link.getPersonId(), k -> new ArrayList<>()).add(post);
                        }
                    });
        }

        records.forEach(e -> {
            e.setOrgs(orgsGrouped.getOrDefault(e.getId(), Collections.emptyList()));
            e.setPosts(postsGrouped.getOrDefault(e.getId(), Collections.emptyList()));
        });
    }
}
