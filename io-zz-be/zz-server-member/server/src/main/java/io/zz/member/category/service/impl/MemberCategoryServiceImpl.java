package io.zz.member.category.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.member.category.dao.MemberCategoryMapper;
import io.zz.member.category.entity.MemberCategory;
import io.zz.member.category.service.BeanConverter;
import io.zz.member.category.service.MemberCategoryService;
import io.zz.member.core.dao.MemberMapper;
import io.zz.member.core.entity.Member;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.TreeDirectionEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 会员分类：id_path 分号包裹且含自身；上级创建后不可修改，禁用前校验启用子级与会员引用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberCategoryServiceImpl extends ServiceImpl<MemberCategoryMapper, MemberCategory>
        implements MemberCategoryService {

    private final BeanConverter beanConverter;
    private final MemberMapper memberMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MemberCategory category = req.getCategory();
        Zssert.checkNonNull(category, "分类不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(category.getName(), "分类名称不能为空");

        MemberCategoryDTO exist = Optional.ofNullable(category.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (category.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "会员分类不存在");
        }

        // 上级创建后不可修改；parentId 为 null 表示本次不改层级（updateById 忽略 null）。
        if (exist != null && category.getParentId() != null) {
            Zssert.check(Objects.equals(exist.getParentId(), category.getParentId()),
                    ResultCode.INVALID_PARAMS, "上级分类创建后不可修改");
        }
        MemberCategory parent = null;
        if (category.getParentId() != null) {
            parent = baseMapper.selectById(category.getParentId());
            Zssert.checkNonNull(parent, ResultCode.INVALID_PARAMS, "上级分类不存在");
            Zssert.check(parent.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "上级分类[{}]已禁用", parent.getName());
        }

        EnableEnum targetStatus = Optional.ofNullable(category.getStatus())
                .orElse(exist == null ? EnableEnum.ENABLE : exist.getStatus());
        if (targetStatus == EnableEnum.DISABLE && exist != null) {
            Zssert.check(baseMapper.selectCount(Wrappers.<MemberCategory>lambdaQuery()
                            .eq(MemberCategory::getParentId, category.getId())
                            .eq(MemberCategory::getStatus, EnableEnum.ENABLE)) == 0,
                    ResultCode.INVALID_PARAMS, "存在启用的子分类，不能禁用");
            Zssert.check(memberMapper.selectCount(Wrappers.<Member>lambdaQuery()
                            .eq(Member::getCategoryId, category.getId())
                            .eq(Member::getStatus, EnableEnum.ENABLE.name())) == 0,
                    ResultCode.INVALID_PARAMS, "存在启用的会员引用，不能禁用");
        }

        if (exist == null) {
            if (StringUtils.isBlank(category.getCode())) {
                category.setCode(generateUniqueCode());
            }
            Zssert.check(count(Wrappers.<MemberCategory>lambdaQuery()
                            .eq(MemberCategory::getCode, category.getCode())) == 0,
                    ResultCode.INVALID_PARAMS, "分类编码[{}]已存在", category.getCode());
            category.setPriority(Optional.ofNullable(category.getPriority()).orElse(0));
            category.setStatus(targetStatus);
            category.setCreator(req.getOperator().getOperatorName());
            category.setCreatorId(req.getOperator().getOperatorId());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            // id_path 列宽 512：预留 bigint 最长 20 位十进制 + 两个分号，深度超限在落库前拒绝
            String parentPath = parent == null ? ""
                    : (StringUtils.isBlank(parent.getIdPath()) ? ";" + parent.getId() + ";" : parent.getIdPath());
            Zssert.check(parentPath.length() + 22 <= 512, ResultCode.INVALID_PARAMS,
                    "分类层级过深（id_path 已达 512 字符上限）");
            try {
                save(category);
            } catch (DuplicateKeyException e) {
                throw ResultCode.INVALID_PARAMS.toException("分类编码[{}]已存在", category.getCode());
            }
            lambdaUpdate().eq(MemberCategory::getId, category.getId())
                    .set(MemberCategory::getIdPath, parentPath + category.getId() + ";")
                    .update();
        } else {
            // 必须在回填 code / modifier 之前判定，否则任何请求都会被当成「有内容需要更新」
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(category, "id");
            category.setCode(exist.getCode());
            category.setModifier(req.getOperator().getOperatorName());
            category.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                updateById(category);
            }
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                req.getUpdateNullFields().forEach(field ->
                        Zssert.check(false, ResultCode.INVALID_PARAMS, "字段[{}]不允许置空", field));
            }
        }

        MemberCategoryDTO upserted = list(ListReq.builder().id(category.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().category(upserted).build();
    }

    @Override
    public IPage<MemberCategoryDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberCategory> wrapper = req.toQueryWrapper();
        return page(PageConverter.toMybatis(req, MemberCategory.class), wrapper)
                .convert(beanConverter::fromMemberCategory);
    }

    @Override
    public List<MemberCategoryDTO> list(ListReq req) {
        QueryWrapper<MemberCategory> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(wrapper.lambda()::orderByAsc);
        }
        return list(wrapper).stream().map(beanConverter::fromMemberCategory).toList();
    }

    @Override
    public List<MemberCategoryTreeNodeDTO> tree(TreeReq req) {
        if (req.getLimitSize() == null) {
            req.setLimitSize(10000);
        }
        if (req.getDirection() != null) {
            Long rootId = req.getRootId();
            Zssert.checkNonNull(rootId, "指定direction时rootId不能为空");
            MemberCategory root = baseMapper.selectById(rootId);
            Zssert.checkNonNull(root, ResultCode.INVALID_PARAMS, "分类不存在");
            String pathPrefix = StringUtils.isBlank(root.getIdPath()) ? ";" + rootId + ";" : root.getIdPath();
            Set<Long> ids = req.getDirection() == TreeDirectionEnum.ASCENDANT
                    ? TreeUtils.pathToIds(root.getIdPath())
                    : list(Wrappers.<MemberCategory>lambdaQuery()
                            .likeRight(MemberCategory::getIdPath, pathPrefix)
                            .last("limit 10000")).stream()
                            .map(MemberCategory::getId)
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
        List<MemberCategoryTreeNodeDTO> nodes = list(req).stream()
                .map(beanConverter::memberCategoryToTreeNode)
                .toList();
        return TreeUtils.buildTree(nodes, req.getDirection() == null ? req.getRootId() : null);
    }

    /** 编码租户内唯一：沿用会员域 UUID 发号，避免跨服务依赖 infra 发号场景。 */
    private String generateUniqueCode() {
        for (int i = 0; i < 10; i++) {
            String code = "MC" + UUIDBuilder.generateCode(8);
            if (lambdaQuery().eq(MemberCategory::getCode, code).count() == 0) {
                return code;
            }
        }
        return "MC" + UUIDBuilder.generateCode(8) + (System.nanoTime() % 1000);
    }
}
