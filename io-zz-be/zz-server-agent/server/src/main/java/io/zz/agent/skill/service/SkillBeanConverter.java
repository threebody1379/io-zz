package io.zz.agent.skill.service;

import io.zz.agent.skill.entity.Skill;
import io.zz.agent.skill.entity.SkillTool;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * skill 域 Bean 转换器（技能、技能工具关联）。
 */
@Mapper(componentModel = "spring", implementationName = "SkillBeanConverterImpl")
public interface SkillBeanConverter {

    /**
     * 必须禁用 builder 模式：DTO 带 @SuperBuilder，MapStruct 1.6 默认走 builder 会因
     * getter 推断的属性名与 builder 方法名大小写不匹配而静默丢字段。
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    SkillService.SkillDTO fromSkill(Skill skill);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    SkillToolService.SkillToolDTO fromSkillTool(SkillTool skillTool);
}
