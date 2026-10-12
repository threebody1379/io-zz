package io.zz.agent.agent.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.agent.dao.AgentDslMapper;
import io.zz.agent.agent.dao.AgentKnowledgeMapper;
import io.zz.agent.agent.entity.AgentKnowledge;
import io.zz.agent.agent.service.AgentBeanConverter;
import io.zz.agent.agent.service.AgentKnowledgeService;
import io.zz.agent.rag.dao.KnowledgeMapper;
import io.zz.agent.rag.entity.Knowledge;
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
public class AgentKnowledgeServiceImpl extends ServiceImpl<AgentKnowledgeMapper, AgentKnowledge> implements AgentKnowledgeService {

    private final AgentBeanConverter beanConverter;
    private final AgentDslMapper agentMapper;
    private final KnowledgeMapper knowledgeMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        AgentKnowledge knowledge = req.getKnowledge();
        Zssert.checkNonNull(knowledge, "智能体知识库不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(knowledge.getAgentId(), "智能体不能为空");
        Zssert.checkNonNull(agentMapper.selectById(knowledge.getAgentId()),
                ResultCode.INVALID_PARAMS, "智能体不存在");
        Zssert.checkNonNull(knowledge.getKnowledgeId(), "知识库不能为空");
        Knowledge k = knowledgeMapper.selectById(knowledge.getKnowledgeId());
        Zssert.checkNonNull(k, ResultCode.INVALID_PARAMS, "知识库不存在");
        // 冗余 code 由知识库实体回填，保证与 knowledge_id 一致，前端无需传
        knowledge.setKnowledgeCode(k.getCode());

        AgentKnowledgeDTO exist = Optional.ofNullable(knowledge.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (exist != null) {
            // 子表外键不可改
            Zssert.check(Objects.equals(exist.getAgentId(), knowledge.getAgentId())
                            && Objects.equals(exist.getKnowledgeId(), knowledge.getKnowledgeId()),
                    ResultCode.INVALID_PARAMS, "智能体与知识库不能修改");
        }

        if (knowledge.getId() == null) {
            Zssert.check(count(Wrappers.<AgentKnowledge>lambdaQuery()
                            .eq(AgentKnowledge::getAgentId, knowledge.getAgentId())
                            .eq(AgentKnowledge::getKnowledgeId, knowledge.getKnowledgeId())) == 0,
                    ResultCode.INVALID_PARAMS, "知识库[{}]已关联", knowledge.getKnowledgeId());
            knowledge.setCreator(req.getOperator().getOperatorName());
            knowledge.setCreatorId(req.getOperator().getOperatorId());
            knowledge.setModifier(req.getOperator().getOperatorName());
            knowledge.setModifierId(req.getOperator().getOperatorId());
            save(knowledge);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            knowledge.setModifier(req.getOperator().getOperatorName());
            knowledge.setModifierId(req.getOperator().getOperatorId());
            if (MybatisPlusHelper.nonNullContent(knowledge, "id")) {
                updateById(knowledge);
            }
        }

        AgentKnowledgeDTO upserted = list(ListReq.builder().id(knowledge.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder()
                .knowledge(upserted)
                .build();
    }

    @Override
    public IPage<AgentKnowledgeDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<AgentKnowledge> wrapper = req.toQueryWrapper();
        IPage<AgentKnowledge> page = page(PageConverter.toMybatis(req, AgentKnowledge.class), wrapper);
        return page.convert(beanConverter::fromAgentKnowledge);
    }

    @Override
    public List<AgentKnowledgeDTO> list(ListReq req) {
        QueryWrapper<AgentKnowledge> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromAgentKnowledge)
                .collect(Collectors.toList());
    }
}
