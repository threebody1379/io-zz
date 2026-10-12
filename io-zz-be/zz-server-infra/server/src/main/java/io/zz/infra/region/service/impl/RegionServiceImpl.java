package io.zz.infra.region.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.region.dao.RegionMapper;
import io.zz.infra.region.domain.Region;
import io.zz.infra.region.event.inner.RegionEventCode;
import io.zz.infra.region.event.inner.payload.RegionUpsertedPayload;
import io.zz.infra.region.service.BeanConverter;
import io.zz.infra.region.service.RegionService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.GeoHashUtils;
import io.zz.support.common.utils.TreeUtils;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 行政区划为全局公共基础数据：实体无 tenantId 字段（表无 tenant_id 列），由 TenantHandler#ignoreTable
 * 自动跳过租户行级隔离，无需标注 @IgnoreTenantSelect；表无操作人字段，基础数据由运营维护。
 * 区划变更发 REGION_UPSERTED 事件，由 ChangeRegionStatusHandler 消费做上下级状态级联（参考 org）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegionServiceImpl extends ServiceImpl<RegionMapper, Region> implements RegionService {

    /**
     * geohash 长度：6 位约 1.2km×0.6km 网格，适配国家/省/市/县行政区划粒度
     */
    private static final int GEO_HASH_LENGTH = 6;

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Region region = req.getRegion();
        Zssert.checkNonNull(region, "行政区划不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // geoHash 不接受外部传入，由 lng/lat 计算；经纬度需成对提供，二者皆空时（如无坐标的国家/大洲）保持为空
        if (region.getLng() != null || region.getLat() != null) {
            Zssert.check(region.getLng() != null && region.getLat() != null,
                    ResultCode.INVALID_PARAMS, "经度(lng)、纬度(lat)必须成对填写");
            region.setGeoHash(GeoHashUtils.encode(region.getLng(), region.getLat(), GEO_HASH_LENGTH));
        }

        RegionDTO exist = Optional.ofNullable(region.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (region.getId() == null) {
            // 新增：主键 IdType.INPUT，由调用方按行政区划编码传入；不填时依赖数据库自增
            save(region);
            isChanged = true;
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(region, "id");
            isChanged = nonNullContent && updateById(region);
        }

        RegionDTO upserted = list(ListReq.builder().id(region.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(RegionEventCode.REGION_UPSERTED,
                    RegionUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .build());
        }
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
        // 树查询需要一次性取全量节点，放宽行数上限避免子树断支（行政区划全国数据在万级以内）
        if (treeReq.getLimitSize() == null) {
            treeReq.setLimitSize(10000);
        }
        List<RegionTreeNodeDTO> regions = list(treeReq).stream()
                .map(beanConverter::regionToTree)
                .toList();

        return TreeUtils.buildTree(regions, treeReq.getRootId());
    }
}
