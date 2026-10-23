package io.zz.ecs.member.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.dao.MemberMapper;
import io.zz.ecs.member.entity.Member;
import io.zz.ecs.member.event.inner.MemberEventCode;
import io.zz.ecs.member.event.inner.payload.MemberUpsertedPayload;
import io.zz.ecs.member.service.MemberBeanConverter;
import io.zz.ecs.member.service.MemberService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MemberServiceImpl extends ServiceImpl<MemberMapper, Member> implements MemberService {

    private final EventProducer eventProducer;
    private final MemberBeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Member member = req.getMember();
        Zssert.checkNonNull(member, "会员不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于特性位叠加与事件 oldValue
        MemberDTO exist = Optional.ofNullable(member.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Member::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            member.setFeature(feature);
        }

        boolean isChanged;
        if (member.getId() == null) {
            member.setCreator(req.getOperator().getOperatorName());
            member.setCreatorId(req.getOperator().getOperatorId());
            member.setModifier(req.getOperator().getOperatorName());
            member.setModifierId(req.getOperator().getOperatorId());
            if (member.getOrgId() == null) {
                member.setOrgId(req.getOperator().getOperatorOrgId());
                member.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(member);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(member, "id");
            member.setModifier(req.getOperator().getOperatorName());
            member.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(member);
        }

        MemberDTO upserted = list(ListReq.builder().id(member.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(MemberEventCode.MEMBER_UPSERTED,
                    MemberUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .member(upserted)
                .build();
    }

    @Override
    public IPage<MemberDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Member> wrapper = req.toQueryWrapper();
        IPage<Member> page = page(PageConverter.toMybatis(req, Member.class), wrapper);

        IPage<MemberDTO> res = page.convert(beanConverter::fromMember);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<MemberDTO> list(ListReq req) {
        QueryWrapper<Member> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<MemberDTO> list = list(wrapper).stream()
                .map(beanConverter::fromMember)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Member.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 会员无关联子表，无需组装
     */
    private void assemble(List<MemberDTO> records, ListReq req) {
        // no-op
    }
}
