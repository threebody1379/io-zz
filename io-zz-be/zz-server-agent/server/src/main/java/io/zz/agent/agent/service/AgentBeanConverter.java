package io.zz.agent.agent.service;

import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.AgentKnowledge;
import io.zz.agent.agent.entity.AgentSkill;
import io.zz.agent.agent.entity.AgentTool;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.agent.entity.AgentUserSession;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * agent 域 Bean 转换器。
 */
@Mapper(componentModel = "spring", implementationName = "AgentBeanConverterImpl")
public interface AgentBeanConverter {

    /**
     * 必须禁用 builder 模式：DTO 带 @SuperBuilder，MapStruct 1.6 默认走 builder 会因
     * getter 推断的属性名与 builder 方法名大小写不匹配而静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    AgentDslService.AgentDslDTO fromAgent(AgentDsl agent);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AgentSkillService.AgentSkillDTO fromAgentSkill(AgentSkill skill);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AgentKnowledgeService.AgentKnowledgeDTO fromAgentKnowledge(AgentKnowledge knowledge);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AgentToolService.AgentToolDTO fromAgentTool(AgentTool tool);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AgentUserSessionService.AgentUserSessionDTO fromAgentUserSession(AgentUserSession session);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AgentUserMsgService.AgentUserMsgDTO fromAgentUserMsg(AgentUserMsg msg);
}
