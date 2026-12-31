package io.zz.mdm.org.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.org.dao.OrgMapper;
import io.zz.mdm.org.dao.OrgPostMapper;
import io.zz.mdm.org.dao.PostMapper;
import io.zz.mdm.org.domain.Org;
import io.zz.mdm.org.domain.OrgPost;
import io.zz.mdm.org.domain.Post;
import io.zz.mdm.org.event.inner.OrgEventCode;
import io.zz.mdm.org.event.inner.payload.OrgUpsertedPayload;
import io.zz.mdm.org.service.BeanConverter;
import io.zz.mdm.org.service.OrgService;
import io.zz.iam.account.AccountApi;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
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
public class OrgServiceImpl extends ServiceImpl<OrgMapper, Org> implements OrgService {

    /** 允许通过 updateNullFields 显式置空的 Java 属性名 */
    private static final Set<String> NULLABLE_FIELDS = Set.of(
            "leaderId", "mobile", "email", "address", "idPath");

    private final OrgPostMapper orgPostMapper;
    private final PostMapper postMapper;
    private final BeanConverter beanConverter;
    private final EventProducer eventProducer;
    private final AccountApi userApi;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Org org = req.getOrg();
        Zssert.checkNonNull(org, "组织不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(org.getName(), "组织名称不能为空");

        OrgDTO exist = Optional.ofNullable(org.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);

        // 上级组织：根节点 parentId 为 null；创建后不可修改，且必须启用
        Org parent = null;
        if (org.getParentId() != null) {
            parent = getById(org.getParentId());
            Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "上级组织不存在");
            Zssert.check(parent.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "上级组织[{}]已禁用", parent.getName());
            if (exist != null) {
                Zssert.check(Objects.equals(org.getParentId(), exist.getParentId()),
                        ResultCode.INVALID_PARAMS, "上级组织创建后不可修改");
            }
        }

        boolean isChanged;
        if (exist == null) {
            Zssert.check(StringUtils.isNotBlank(org.getCode()), ResultCode.INVALID_PARAMS, "组织编码不能为空");
            Zssert.check(count(Wrappers.<Org>lambdaQuery().eq(Org::getCode, org.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "组织编码[{}]已存在", org.getCode());
            if (org.getOrgType() == null) {
                org.setOrgType(Org.OrgType.DEPARTMENT);
            }
            if (org.getStatus() == null) {
                org.setStatus(EnableEnum.ENABLE);
            }
            org.setIdPath(null);
            org.setCreator(req.getOperator().getOperatorName());
            org.setCreatorId(req.getOperator().getOperatorId());
            org.setModifier(req.getOperator().getOperatorName());
            org.setModifierId(req.getOperator().getOperatorId());
            save(org);
            // id_path 分号包裹、含自身：;parentId;...;id;
            String parentPath = parent == null ? ""
                    : (StringUtils.isBlank(parent.getIdPath())
                    ? ";" + parent.getId() + ";" : parent.getIdPath());
            Zssert.check(parentPath.length() + 22 <= 512, ResultCode.INVALID_PARAMS, "组织层级过深");
            lambdaUpdate().eq(Org::getId, org.getId())
                    .set(Org::getIdPath, parentPath + org.getId() + ";").update();
            isChanged = true;
        } else {
            org.setCode(exist.getCode());
            org.setIdPath(null);
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(org, "id");
            org.setModifier(req.getOperator().getOperatorName());
            org.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(org);
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<Org> nullUpdater = Wrappers.<Org>update().eq("id", org.getId());
                for (String field : req.getUpdateNullFields()) {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Org.class, field), null);
                }
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        // 组织-岗位关联：null 不改、空列表清空、传入列表全量覆盖
        if (req.getPostIds() != null) {
            Set<Long> postIds = new LinkedHashSet<>(req.getPostIds());
            if (!postIds.isEmpty()) {
                long valid = postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                        .in(Post::getId, postIds)
                        .eq(Post::getStatus, EnableEnum.ENABLE));
                Zssert.check(valid == postIds.size(), ResultCode.INVALID_PARAMS, "岗位不存在或已禁用");
            }
            long removed = orgPostMapper.delete(Wrappers.<OrgPost>lambdaQuery()
                    .eq(OrgPost::getOrgId, org.getId()));
            int priority = 0;
            for (Long postId : postIds) {
                OrgPost link = OrgPost.builder()
                        .orgId(org.getId())
                        .postId(postId)
                        .priority(priority++)
                        .creator(req.getOperator().getOperatorName())
                        .creatorId(req.getOperator().getOperatorId())
                        .modifier(req.getOperator().getOperatorName())
                        .modifierId(req.getOperator().getOperatorId())
                        .build();
                orgPostMapper.insert(link);
            }
            isChanged = removed > 0 || !postIds.isEmpty() || isChanged;
        }

        OrgDTO upserted = list(ListReq.builder().id(org.getId()).needPosts(true).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OrgEventCode.ORG_UPSERTED,
                    OrgUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .build());
        }
        return UpsertDTO.builder().org(upserted).build();
    }

    @Override
    public IPage<OrgDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Org> wrapper = req.toQueryWrapper();
        IPage<OrgDTO> converted = page(PageConverter.toMybatis(req, Org.class), wrapper)
                .convert(beanConverter::fromOrg);
        assemble(converted.getRecords(), req);
        return converted;
    }

    @Override
    public List<OrgDTO> list(ListReq req) {
        QueryWrapper<Org> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(field -> wrapper.lambda().orderByAsc(field));
        }
        List<OrgDTO> records = list(wrapper).stream()
                .map(beanConverter::fromOrg)
                .collect(Collectors.toList());
        assemble(records, req);
        return records;
    }

    @Override
    public List<OrgTreeNodeDTO> tree(TreeReq req) {
        if (req.getDirection() != null) {
            Long rootId = req.getRootId();
            Zssert.checkNonNull(rootId, "指定direction时rootId不能为空");
            Org root = getById(rootId);
            Zssert.checkNonNull(root, ResultCode.INVALID_PARAMS, "组织不存在");
            Set<Long> ids = req.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<Org>lambdaQuery()
                    .like(Org::getIdPath, ";" + rootId + ";")
                    .last("limit 10000")).stream()
                    .map(Org::getId)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            ids.add(rootId);
            if (req.getIds() != null) {
                ids.retainAll(req.getIds());
            }
            if (ids.isEmpty()) {
                return List.of();
            }
            req.setIds(ids);
        }
        List<OrgTreeNodeDTO> nodes = list(req).stream()
                .map(e -> {
                    OrgTreeNodeDTO node = beanConverter.orgToTree(e);
                    node.setPosts(e.getPosts());
                    node.setLeader(e.getLeader());
                    return node;
                })
                .toList();
        return TreeUtils.buildTree(nodes, req.getDirection() == null ? req.getRootId() : null);
    }

    private void assemble(List<OrgDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (BooleanUtils.isTrue(req.getNeedPosts())) {
            Set<Long> orgIds = records.stream().map(Org::getId).collect(Collectors.toSet());
            List<OrgPost> links = orgPostMapper.selectList(Wrappers.<OrgPost>lambdaQuery()
                    .in(OrgPost::getOrgId, orgIds)
                    .last("limit 10000"));
            if (!links.isEmpty()) {
                Set<Long> postIds = links.stream().map(OrgPost::getPostId).collect(Collectors.toSet());
                Map<Long, Post> postMap = postMapper.selectList(Wrappers.<Post>lambdaQuery()
                                .in(Post::getId, postIds)
                                .last("limit 10000")).stream()
                        .collect(Collectors.toMap(Post::getId, Function.identity()));
                Map<Long, List<Post>> grouped = links.stream()
                        .collect(Collectors.groupingBy(OrgPost::getOrgId,
                                Collectors.mapping(link -> postMap.get(link.getPostId()), Collectors.toList())));
                records.forEach(e -> e.setPosts(grouped.getOrDefault(e.getId(), Collections.emptyList())));
            }
        }

        // 部门主管：leaderId 来自组织主档，用户信息仍由 iam 账号域提供
        if (BooleanUtils.isTrue(req.getNeedLeader())) {
            Set<Long> leaderIds = records.stream()
                    .map(Org::getLeaderId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!leaderIds.isEmpty()) {
                Map<Long, AccountApi.AccountVO> leaderMap = userApi.list(AccountApi.ListByIdsReq.builder()
                                .ids(leaderIds)
                                .build()).stream()
                        .collect(Collectors.toMap(AccountApi.AccountVO::getId, Function.identity(), (a, b) -> a));
                records.forEach(e -> e.setLeader(leaderMap.get(e.getLeaderId())));
            }
        }
    }
}
