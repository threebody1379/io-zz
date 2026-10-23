package io.zz.ecs.member.core.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.core.dao.MemberAddressMapper;
import io.zz.ecs.member.core.entity.MemberAddress;
import io.zz.ecs.member.core.service.BeanConverter;
import io.zz.ecs.member.core.service.MemberAddressService;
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
 * 会员收货地址：标准 upsert 流程（不发事件）；默认地址唯一（设置默认时清掉该会员其它地址的默认位）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAddressServiceImpl extends ServiceImpl<MemberAddressMapper, MemberAddress> implements MemberAddressService {

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MemberAddress address = req.getAddress();
        Zssert.checkNonNull(address, "收货地址不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(address.getMemberId(), "会员不能为空");
        Zssert.checkStringNotEmpty(address.getReceiverName(), "收货人不能为空");
        Zssert.checkStringNotEmpty(address.getReceiverPhone(), "收货电话不能为空");
        Zssert.checkStringNotEmpty(address.getProvince(), "省不能为空");
        Zssert.checkStringNotEmpty(address.getCity(), "市不能为空");
        Zssert.checkStringNotEmpty(address.getDistrict(), "区/县不能为空");
        Zssert.checkStringNotEmpty(address.getDetail(), "详细地址不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        MemberAddressDTO exist = Optional.ofNullable(address.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean enableDefault = !CollectionUtils.isEmpty(req.getEnableFeatures())
                && req.getEnableFeatures().contains(MemberAddress.Feature.DEFAULT);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(MemberAddress::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            address.setFeature(feature);
        }

        boolean isChanged;
        if (address.getId() == null) {
            address.setStatus(Optional.ofNullable(address.getStatus()).orElse(EnableEnum.ENABLE));
            address.setCreator(req.getOperator().getOperatorName());
            address.setCreatorId(req.getOperator().getOperatorId());
            address.setModifier(req.getOperator().getOperatorName());
            address.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(address);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "收货地址不存在");
            Zssert.check(Objects.equals(exist.getMemberId(), address.getMemberId()),
                    ResultCode.INVALID_PARAMS, "会员不能修改");
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(address, "id");
            address.setModifier(req.getOperator().getOperatorName());
            address.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(address);
        }

        // 默认地址唯一：清掉该会员其它地址的默认位
        if (enableDefault) {
            clearOtherDefault(address.getMemberId(), address.getId());
        }

        MemberAddressDTO upserted = list(ListReq.builder().id(address.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .address(upserted)
                .build();
    }

    @Override
    public IPage<MemberAddressDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberAddress> wrapper = req.toQueryWrapper();
        IPage<MemberAddress> page = page(PageConverter.toMybatis(req, MemberAddress.class), wrapper);

        IPage<MemberAddressDTO> res = page.convert(beanConverter::fromMemberAddress);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        return res;
    }

    @Override
    public List<MemberAddressDTO> list(ListReq req) {
        QueryWrapper<MemberAddress> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        return list(wrapper).stream()
                .map(beanConverter::fromMemberAddress)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberAddress.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 清掉该会员其它地址的默认位（会员地址量很小，直接查出来在内存里判断，避免位运算 SQL）。
     */
    private void clearOtherDefault(Long memberId, Long excludeId) {
        List<MemberAddress> addresses = baseMapper.selectList(Wrappers.<MemberAddress>lambdaQuery()
                .eq(MemberAddress::getMemberId, memberId)
                .last("limit 10000"));
        List<MemberAddress> others = addresses.stream()
                .filter(e -> !Objects.equals(e.getId(), excludeId))
                .filter(e -> MemberAddress.Feature.DEFAULT.isEnabled(e.getFeature()))
                .collect(Collectors.toList());
        for (MemberAddress other : others) {
            updateById(MemberAddress.builder()
                    .id(other.getId())
                    .feature(BitMask.disableBits(other.getFeature(), MemberAddress.Feature.DEFAULT))
                    .build());
        }
    }
}
