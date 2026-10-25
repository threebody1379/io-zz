package io.zz.ecs.goods.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.goods.dao.AttrMapper;
import io.zz.ecs.goods.entity.Attr;
import io.zz.ecs.goods.service.AttrService;
import io.zz.ecs.goods.service.BeanConverter;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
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
 * 商品属性（挂分类，供 SPU/SKU 挂载）维护。
 * <p>
 * code 在同一分类下唯一且创建后不可变；type 决定录入方式，options 存 SELECT/MULTI_SELECT 的选项。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttrServiceImpl extends ServiceImpl<AttrMapper, Attr> implements AttrService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Attr attr = req.getAttr();
        Zssert.checkNonNull(attr, "商品属性不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(attr.getName(), "属性名称不能为空");

        // 旧值：用于编码保持不可变
        AttrDTO exist = Optional.ofNullable(attr.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (attr.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "商品属性不存在");
        }

        if (attr.getId() == null) {
            // 编码：全局唯一；不传由系统生成
            if (attr.getCode() != null) {
                Zssert.check(count(Wrappers.<Attr>lambdaQuery()
                        .eq(Attr::getCode, attr.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "属性编码[{}]已存在", attr.getCode());
            } else {
                attr.setCode(IdWorker.getIdStr(Attr.class));
            }
            if (attr.getType() == null) {
                attr.setType(Attr.AttrTypeEnum.INPUT);
            }
            if (attr.getScopes() == null) {
                attr.setScopes(List.of(Attr.AttrScopeEnum.CATEGORY));
            }
            if (attr.getPriority() == null) {
                attr.setPriority(0);
            }
            if (attr.getStatus() == null) {
                attr.setStatus(EnableEnum.ENABLE);
            }
            // 选项型属性必须有选项
            if (attr.getType() == Attr.AttrTypeEnum.SELECT
                    || attr.getType() == Attr.AttrTypeEnum.MULTI_SELECT) {
                Zssert.check(!CollectionUtils.isEmpty(attr.getOptions()),
                        ResultCode.INVALID_PARAMS, "选项型属性[{}]必须至少包含一个选项", attr.getName());
            }
            attr.setCreator(req.getOperator().getOperatorName());
            attr.setCreatorId(req.getOperator().getOperatorId());
            attr.setModifier(req.getOperator().getOperatorName());
            attr.setModifierId(req.getOperator().getOperatorId());
            save(attr);
        } else {
            // 编码创建后不可变（同表单约定）
            attr.setCode(exist.getCode());
            attr.setModifier(req.getOperator().getOperatorName());
            attr.setModifierId(req.getOperator().getOperatorId());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            if (MybatisPlusHelper.nonNullContent(attr, "id")) {
                updateById(attr);
            }
        }

        AttrDTO upserted = list(ListReq.builder().id(attr.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .attr(upserted)
                .build();
    }

    @Override
    public IPage<AttrDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("priority__ASC", "id__DESC"));
        }
        QueryWrapper<Attr> wrapper = req.toQueryWrapper();
        IPage<Attr> page = page(PageConverter.toMybatis(req, Attr.class), wrapper);
        return page.convert(beanConverter::fromAttr);
    }

    @Override
    public List<AttrDTO> list(ListReq req) {
        QueryWrapper<Attr> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        } else {
            wrapper.lambda().orderByAsc(Attr::getPriority).orderByAsc(Attr::getId);
        }
        return list(wrapper).stream()
                .map(beanConverter::fromAttr)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Attr.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
