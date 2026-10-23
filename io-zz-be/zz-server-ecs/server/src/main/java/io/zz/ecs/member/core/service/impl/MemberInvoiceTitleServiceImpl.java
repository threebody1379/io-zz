package io.zz.ecs.member.core.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.core.dao.MemberInvoiceTitleMapper;
import io.zz.ecs.member.core.entity.MemberInvoiceTitle;
import io.zz.ecs.member.core.service.BeanConverter;
import io.zz.ecs.member.core.service.MemberInvoiceTitleService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 会员发票抬头：标准 upsert 流程（不发事件）；默认抬头唯一（设置默认时清掉该会员其它抬头的默认位）。
 * 单位抬头必须填纳税人识别号。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberInvoiceTitleServiceImpl extends ServiceImpl<MemberInvoiceTitleMapper, MemberInvoiceTitle> implements MemberInvoiceTitleService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MemberInvoiceTitle invoiceTitle = req.getInvoiceTitle();
        Zssert.checkNonNull(invoiceTitle, "发票抬头不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(invoiceTitle.getMemberId(), "会员不能为空");
        Zssert.checkNonNull(invoiceTitle.getType(), "抬头类型不能为空");
        Zssert.checkStringNotEmpty(invoiceTitle.getTitle(), "抬头名称不能为空");
        if (invoiceTitle.getType() == MemberInvoiceTitle.Type.COMPANY) {
            Zssert.checkStringNotEmpty(invoiceTitle.getTaxNo(), "纳税人识别号不能为空");
        }

        // 旧值：用于特性位叠加与事件 oldValue
        MemberInvoiceTitleDTO exist = Optional.ofNullable(invoiceTitle.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean enableDefault = !CollectionUtils.isEmpty(req.getEnableFeatures())
                && req.getEnableFeatures().contains(MemberInvoiceTitle.Feature.DEFAULT);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(MemberInvoiceTitle::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            invoiceTitle.setFeature(feature);
        }

        boolean isChanged;
        if (invoiceTitle.getId() == null) {
            invoiceTitle.setStatus(Optional.ofNullable(invoiceTitle.getStatus()).orElse(EnableEnum.ENABLE));
            invoiceTitle.setCreator(req.getOperator().getOperatorName());
            invoiceTitle.setCreatorId(req.getOperator().getOperatorId());
            invoiceTitle.setModifier(req.getOperator().getOperatorName());
            invoiceTitle.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(invoiceTitle);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "发票抬头不存在");
            Zssert.check(Objects.equals(exist.getMemberId(), invoiceTitle.getMemberId()),
                    ResultCode.INVALID_PARAMS, "会员不能修改");
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(invoiceTitle, "id");
            invoiceTitle.setModifier(req.getOperator().getOperatorName());
            invoiceTitle.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(invoiceTitle);
        }

        // 默认抬头唯一：清掉该会员其它抬头的默认位
        if (enableDefault) {
            clearOtherDefault(invoiceTitle.getMemberId(), invoiceTitle.getId());
        }

        MemberInvoiceTitleDTO upserted = list(ListReq.builder().id(invoiceTitle.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .invoiceTitle(upserted)
                .build();
    }

    @Override
    public IPage<MemberInvoiceTitleDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberInvoiceTitle> wrapper = req.toQueryWrapper();
        IPage<MemberInvoiceTitle> page = page(PageConverter.toMybatis(req, MemberInvoiceTitle.class), wrapper);

        IPage<MemberInvoiceTitleDTO> res = page.convert(beanConverter::fromMemberInvoiceTitle);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        return res;
    }

    @Override
    public List<MemberInvoiceTitleDTO> list(ListReq req) {
        QueryWrapper<MemberInvoiceTitle> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        return list(wrapper).stream()
                .map(beanConverter::fromMemberInvoiceTitle)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberInvoiceTitle.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 清掉该会员其它抬头的默认位（会员抬头量很小，直接查出来在内存里判断，避免位运算 SQL）。
     */
    private void clearOtherDefault(Long memberId, Long excludeId) {
        List<MemberInvoiceTitle> titles = baseMapper.selectList(Wrappers.<MemberInvoiceTitle>lambdaQuery()
                .eq(MemberInvoiceTitle::getMemberId, memberId)
                .last("limit 10000"));
        List<MemberInvoiceTitle> others = titles.stream()
                .filter(e -> !Objects.equals(e.getId(), excludeId))
                .filter(e -> MemberInvoiceTitle.Feature.DEFAULT.isEnabled(e.getFeature()))
                .collect(Collectors.toList());
        for (MemberInvoiceTitle other : others) {
            updateById(MemberInvoiceTitle.builder()
                    .id(other.getId())
                    .feature(BitMask.disableBits(other.getFeature(), MemberInvoiceTitle.Feature.DEFAULT))
                    .build());
        }
    }
}
