package io.zz.agent.harness.factory.adapter;

import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.skill.repository.AgentSkillRepositoryInfo;
import io.agentscope.core.skill.util.SkillFileSystemHelper;
import lombok.extern.slf4j.Slf4j;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Harness 技能仓库：把 graph 侧 {@code SkillBuilder} 解析出的技能目录（每个含 SKILL.md）
 * 加载为 AgentScope {@link AgentSkill}，只读暴露给 {@code HarnessAgent} 的技能系统。
 * <p>
 * 与 graph 侧 {@code UnzippedSkillRegistry} 数据源一致（同一份技能目录），但适配 AgentScope
 * {@link AgentSkillRepository} 接口，让 Harness 原生的技能加载工具（{@code load_skill}）
 * 可以发现并读取这些技能。
 * <p>
 * 只读：{@code save}/{@code delete} 直接返回 false，不修改技能包。
 */
@Slf4j
public class HarnessSkillRepository implements AgentSkillRepository {

    private static final String SOURCE = "zz-harness-skills";

    private final Map<String, AgentSkill> skillsByName = new LinkedHashMap<>();
    private boolean writeable = false;

    public HarnessSkillRepository(List<Path> skillDirectories) {
        if (skillDirectories != null) {
            for (Path dir : skillDirectories) {
                try {
                    AgentSkill skill = SkillFileSystemHelper.loadSkillFromDirectory(dir, SOURCE);
                    if (skill != null && skill.getName() != null) {
                        skillsByName.put(skill.getName(), skill);
                        log.info("Loaded harness skill: {} from {}", skill.getName(), dir);
                    }
                } catch (Exception e) {
                    log.warn("Failed to load skill from directory: {}", dir, e);
                }
            }
        }
    }

    @Override
    public AgentSkill getSkill(String name) {
        return skillsByName.get(name);
    }

    @Override
    public List<String> getAllSkillNames() {
        return List.copyOf(skillsByName.keySet());
    }

    @Override
    public List<AgentSkill> getAllSkills() {
        return List.copyOf(skillsByName.values());
    }

    @Override
    public boolean save(List<AgentSkill> skills, boolean overwrite) {
        return false;
    }

    @Override
    public boolean delete(String name) {
        return false;
    }

    @Override
    public boolean skillExists(String name) {
        return skillsByName.containsKey(name);
    }

    @Override
    public AgentSkillRepositoryInfo getRepositoryInfo() {
        return new AgentSkillRepositoryInfo("filesystem", SOURCE, writeable);
    }

    @Override
    public String getSource() {
        return SOURCE;
    }

    @Override
    public void setWriteable(boolean writeable) {
        this.writeable = writeable;
    }

    @Override
    public boolean isWriteable() {
        return writeable;
    }
}
