package io.zz.mdm.region.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.mdm.region.dao.RegionMapper;
import io.zz.mdm.region.domain.Region;
import io.zz.mdm.region.service.BeanConverter;
import io.zz.mdm.region.service.RegionService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.GeoHashUtils;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 行政区划主档。实体继承 UpsertTenantEntity（含 tenant_id），由 TenantHandler 自动做行级隔离，
 * 无需标注 @IgnoreTenantSelect；审计字段由 WebOperator 注入。
 * 不发领域事件：层级与启停状态由管理端显式维护，不做上下级级联。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegionServiceImpl extends ServiceImpl<RegionMapper, Region> implements RegionService {

    /**
     * geohash 长度：6 位约 1.2km×0.6km 网格，适配国家/省/市/县行政区划粒度
     */
    private static final int GEO_HASH_LENGTH = 6;

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Region region = req.getRegion();
        Zssert.checkNonNull(region, "行政区划不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(region.getName(), "行政区划名称不能为空");
        Zssert.checkStringNotEmpty(region.getCode(), "行政区划编码不能为空");

        RegionDTO exist = Optional.ofNullable(region.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (region.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "行政区划不存在");
            // code 是业务身份，且被业务表以字符串冗余，创建后不可改
            Zssert.check(region.getCode().equals(exist.getCode()),
                    ResultCode.INVALID_PARAMS, "行政区划编码创建后不可修改");
        }

        // geoHash 不接受外部传入，由 lng/lat 计算；经纬度需成对提供，二者皆空时保持为空
        if (region.getLng() != null || region.getLat() != null) {
            Zssert.check(region.getLng() != null && region.getLat() != null,
                    ResultCode.INVALID_PARAMS, "经度(lng)、纬度(lat)必须成对填写");
            region.setGeoHash(GeoHashUtils.encode(region.getLng(), region.getLat(), GEO_HASH_LENGTH));
        }

        // 父级必须在同一租户内存在；level 缺省时按父级推算（顶级为 0）
        Long parentId = region.getParentId() != null && region.getParentId() != 0L ? region.getParentId() : null;
        if (parentId != null) {
            Zssert.check(exist == null || !parentId.equals(exist.getId()),
                    ResultCode.INVALID_PARAMS, "父级区域不能是自己");
            RegionDTO parent = list(ListReq.builder().id(parentId).build()).stream().findFirst().orElse(null);
            Zssert.checkNonNull(parent, ResultCode.ENTITY_NOT_FOUND, "父级区域不存在");
            if (region.getLevel() == null) {
                region.setLevel((short) (Optional.ofNullable(parent.getLevel()).orElse((short) 0) + 1));
            }
        } else if (region.getLevel() == null) {
            region.setLevel((short) 0);
        }
        Zssert.check(region.getLevel() >= 0 && region.getLevel() <= 4,
                ResultCode.INVALID_PARAMS, "层级必须在 0~4 之间");

        boolean isNew = exist == null;
        // 必须在回填 code / 审计字段之前判定，否则任何请求都会被当成「有内容需要更新」
        boolean nonNullContent = isNew || MybatisPlusHelper.nonNullContent(region, "id");
        if (isNew) {
            if (region.getStatus() == null) {
                region.setStatus(EnableEnum.ENABLE);
            }
            region.setCreator(req.getOperator().getOperatorName());
            region.setCreatorId(req.getOperator().getOperatorId());
        } else {
            region.setCode(exist.getCode());
        }
        region.setModifier(req.getOperator().getOperatorName());
        region.setModifierId(req.getOperator().getOperatorId());

        try {
            if (isNew) {
                Zssert.check(count(Wrappers.<Region>lambdaQuery().eq(Region::getCode, region.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "行政区划编码[{}]已存在", region.getCode());
                save(region);
            } else if (nonNullContent) {
                updateById(region);
            }
        } catch (DuplicateKeyException e) {
            throw ResultCode.INVALID_PARAMS.toException("行政区划编码[{}]已存在", region.getCode());
        }

        RegionDTO upserted = list(ListReq.builder().id(region.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .region(upserted)
                .build();
    }

    @Override
    public IPage<RegionDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Region> wrapper = req.toQueryWrapper();
        IPage<Region> page = page(PageConverter.toMybatis(req, Region.class), wrapper);
        return page.convert(beanConverter::fromRegion);
    }

    @Override
    public List<RegionDTO> list(ListReq req) {
        QueryWrapper<Region> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromRegion)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Region.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public List<RegionTreeNodeDTO> tree(TreeReq treeReq) {
        // 树查询需要一次性取全量节点，放宽行数上限避免子树断支（租户内区划数据在万级以内）
        if (treeReq.getLimitSize() == null) {
            treeReq.setLimitSize(10000);
        }
        List<RegionTreeNodeDTO> regions = list(treeReq).stream()
                .map(beanConverter::regionToTree)
                .toList();

        return TreeUtils.buildTree(regions, treeReq.getRootId());
    }
}
