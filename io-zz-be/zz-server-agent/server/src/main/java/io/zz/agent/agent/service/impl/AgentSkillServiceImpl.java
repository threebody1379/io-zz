package io.zz.agent.agent.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.agent.dao.AgentDslMapper;
import io.zz.agent.agent.dao.AgentSkillMapper;
import io.zz.agent.agent.entity.AgentSkill;
import io.zz.agent.agent.service.AgentBeanConverter;
import io.zz.agent.agent.service.AgentSkillService;
import io.zz.agent.skill.dao.SkillMapper;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentSkillServiceImpl extends ServiceImpl<AgentSkillMapper, AgentSkill> implements AgentSkillService {

    private final AgentBeanConverter beanConverter;
    private final AgentDslMapper agentMapper;
    private final SkillMapper skillMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        AgentSkill skill = req.getSkill();
        Zssert.checkNonNull(skill, "智能体技能不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(skill.getAgentId(), "智能体不能为空");
        Zssert.checkNonNull(agentMapper.selectById(skill.getAgentId()),
                ResultCode.INVALID_PARAMS, "智能体不存在");
        Zssert.checkNonNull(skill.getSkillId(), "技能不能为空");
        Zssert.checkNonNull(skillMapper.selectById(skill.getSkillId()),
                ResultCode.INVALID_PARAMS, "技能不存在");

        AgentSkillDTO exist = Optional.ofNullable(skill.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getAgentId(), skill.getAgentId())
                            && Objects.equals(exist.getSkillId(), skill.getSkillId()),
                    ResultCode.INVALID_PARAMS, "智能体与技能不能修改");
        }

        boolean isChanged;
        if (skill.getId() == null) {
            Zssert.check(count(Wrappers.<AgentSkill>lambdaQuery()
                            .eq(AgentSkill::getAgentId, skill.getAgentId())
                            .eq(AgentSkill::getSkillId, skill.getSkillId())) == 0,
                    ResultCode.INVALID_PARAMS, "技能[{}]已关联", skill.getSkillId());
            skill.setCreator(req.getOperator().getOperatorName());
            skill.setCreatorId(req.getOperator().getOperatorId());
            skill.setModifier(req.getOperator().getOperatorName());
            skill.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(skill);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(skill, "id");
            skill.setModifier(req.getOperator().getOperatorName());
            skill.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(skill);
        }

        AgentSkillDTO upserted = list(ListReq.builder().id(skill.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 变更事件已移除：保留 isChanged 标记结构，不再发送消息
        }
        return UpsertDTO.builder()
                .skill(upserted)
                .build();
    }

    @Override
    public IPage<AgentSkillDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<AgentSkill> wrapper = req.toQueryWrapper();
        IPage<AgentSkill> page = page(PageConverter.toMybatis(req, AgentSkill.class), wrapper);
        return page.convert(beanConverter::fromAgentSkill);
    }

    @Override
    public List<AgentSkillDTO> list(ListReq req) {
        QueryWrapper<AgentSkill> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromAgentSkill)
                .collect(Collectors.toList());
    }
}
