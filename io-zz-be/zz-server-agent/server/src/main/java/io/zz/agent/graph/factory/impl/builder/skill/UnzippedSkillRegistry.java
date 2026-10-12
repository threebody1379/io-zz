package io.zz.agent.graph.factory.impl.builder.skill;

import com.alibaba.cloud.ai.graph.skills.SkillMetadata;
import com.alibaba.cloud.ai.graph.skills.registry.AbstractSkillRegistry;
import com.alibaba.cloud.ai.graph.skills.registry.filesystem.SkillScanner;
import io.zz.agent.skill.entity.Skill;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.prompt.SystemPromptTemplate;
import org.springframework.util.CollectionUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;

import static com.alibaba.cloud.ai.graph.skills.registry.filesystem.FileSystemSkillRegistry.DEFAULT_SYSTEM_PROMPT_TEMPLATE;

/**
 * 解压后目录的技能注册表。
 * <p>
 * 与 {@code FileSystemSkillRegistry} 扫描 {@code <传入目录>/<技能名>/SKILL.md} 不同，
 * 本实现只认<b>传入目录本身</b>下的 {@code SKILL.md}（即 {@code <传入目录>/SKILL.md}），
 * 因此一个目录对应一个技能，适用于「技能包解压到独立目录」的场景；
 * 一个智能体的多个技能可以注册到同一个实例（见 {@link Builder#addSkillDirectory(String)}），
 * 避免为每个技能各建一个 hook 导致 {@code read_skill} 工具重名。
 *
 * <p><b>示例：</b>
 * <pre>{@code
 * UnzippedSkillRegistry registry = UnzippedSkillRegistry.builder()
 *         .addSkillDirectory("/tmp/skills/web-research")
 *         .addSkillDirectory("/tmp/skills/pdf-extractor")
 *         .build();
 * }</pre>
 */
@Slf4j
public class UnzippedSkillRegistry extends AbstractSkillRegistry {

    /**
     * 技能入口文件名。
     */
    public static final String SKILL_FILE_NAME = "SKILL.md";

    /**
     * 技能来源标识，用于 {@link SkillMetadata#getSource()}。
     */
    private static final String SOURCE = "unzipped";

    /**
     * 技能根目录列表，每个目录下直接存放 SKILL.md。
     */
    private final List<String> skillDirectories;

    /**
     * 技能目录 -> 生效上下文（已按 agentSkill 覆盖 skill 的规则合并）。
     */
    private final Map<String, List<Skill.Context>> contexts;

    private final SkillScanner scanner = new SkillScanner();

    private final SystemPromptTemplate systemPromptTemplate;

    private UnzippedSkillRegistry(Builder builder) {
        this.skillDirectories = List.copyOf(builder.skillDirectories);
        this.contexts = Map.copyOf(builder.contexts);
        this.systemPromptTemplate = builder.systemPromptTemplate != null
                ? builder.systemPromptTemplate
                : SystemPromptTemplate.builder().template(DEFAULT_SYSTEM_PROMPT_TEMPLATE).build();

        if (builder.autoLoad) {
            loadSkillsToRegistry();
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * 逐个加载技能根目录下的 SKILL.md，一个目录只产生一个技能，顺序与注册顺序一致。
     */
    @Override
    protected void loadSkillsToRegistry() {
        // 保持注册顺序，使系统提示词中的技能列表与技能优先级一致
        Map<String, SkillMetadata> loadedSkills = new LinkedHashMap<>();

        for (String skillDirectory : skillDirectories) {
            if (skillDirectory == null || skillDirectory.isEmpty()) {
                log.warn("Skip empty skill directory, no skill loaded from it");
                continue;
            }

            Path skillPath = Path.of(skillDirectory);
            if (!Files.isDirectory(skillPath)) {
                log.warn("Skill directory does not exist or is not a directory: {}", skillDirectory);
                continue;
            }

            try {
                // loadSkill 直接读取 <skillPath>/SKILL.md 并解析 frontmatter
                SkillMetadata metadata = scanner.loadSkill(skillPath, SOURCE);
                if (metadata != null) {
                    loadedSkills.put(metadata.getName(), metadata);
                    log.info("Loaded skill: {} from {}", metadata.getName(), skillPath);
                }
            } catch (Exception e) {
                log.error("Failed to load skill from {}: {}", skillPath, e.getMessage(), e);
            }
        }

        this.skills = loadedSkills;
    }

    @Override
    public String readSkillContent(String name) throws IOException {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("Skill name cannot be null or empty");
        }

        Optional<SkillMetadata> skillOpt = get(name);
        if (skillOpt.isEmpty()) {
            throw new IllegalStateException("Skill not found: " + name);
        }

        return skillOpt.get().loadFullContent();
    }

    @Override
    public String getSkillLoadInstructions() {
        StringJoiner locations = new StringJoiner("\n");
        for (String skillDirectory : skillDirectories) {
            locations.add(String.format("- `%s`", skillDirectory));
        }

        StringJoiner contextSection = new StringJoiner("\n");
        for (Map.Entry<String, List<Skill.Context>> entry : contexts.entrySet()) {
            List<Skill.Context> ctxs = entry.getValue();
            if (CollectionUtils.isEmpty(ctxs)) {
                continue;
            }
            contextSection.add(String.format("- `%s`", entry.getKey()));
            for (Skill.Context ctx : ctxs) {
                contextSection.add(String.format("    - %s: %s (required=%s)",
                        ctx.getKey(), ctx.getDescription(), ctx.getRequired()));
            }
        }

        return "**Skill Locations:**\n"
                + locations + "\n"
                + "\n"
                + "**Skill Path Format:**\n"
                + "Each skill has a unique id shown in the skill list above. "
                + "Use the exact id shown when calling `read_skill` to read the SKILL.md file.\n"
                + (contextSection.length() > 0
                    ? "\n**Skill Contexts:**\n" + contextSection + "\n"
                    : "");
    }

    @Override
    public String getRegistryType() {
        return "Unzipped";
    }

    @Override
    public SystemPromptTemplate getSystemPromptTemplate() {
        return systemPromptTemplate;
    }

    /**
     * 全部技能根目录（各自包含 SKILL.md 的目录）的绝对路径快照。
     */
    public List<String> getSkillDirectories() {
        return skillDirectories;
    }

    /**
     * {@link UnzippedSkillRegistry} 构建器。
     */
    public static class Builder {

        private final List<String> skillDirectories = new ArrayList<>();

        private final Map<String, List<Skill.Context>> contexts = new LinkedHashMap<>();

        private boolean autoLoad = true;

        private SystemPromptTemplate systemPromptTemplate;

        /**
         * 设置技能目录 -> 生效上下文映射（key=技能目录，value=已按 agentSkill 覆盖 skill 规则合并的上下文）。
         */
        public Builder contexts(Map<String, List<Skill.Context>> contexts) {
            if (contexts != null) {
                this.contexts.putAll(contexts);
            }
            return this;
        }

        /**
         * 设置单个技能根目录，即 SKILL.md 所在目录。
         *
         * @param skillDirectory 技能根目录路径
         * @return this
         */
        public Builder skillDirectory(String skillDirectory) {
            return addSkillDirectory(skillDirectory);
        }

        /**
         * 追加一个技能根目录，SKILL.md 直接位于该目录下。
         *
         * @param skillDirectory 技能根目录路径
         * @return this
         */
        public Builder addSkillDirectory(String skillDirectory) {
            this.skillDirectories.add(skillDirectory);
            return this;
        }

        /**
         * 批量追加技能根目录，顺序即系统提示词中的技能顺序。
         *
         * @param skillDirectories 技能根目录集合
         * @return this
         */
        public Builder addSkillDirectories(Collection<String> skillDirectories) {
            if (skillDirectories != null) {
                this.skillDirectories.addAll(skillDirectories);
            }
            return this;
        }

        /**
         * 是否在构造时自动加载技能，默认 {@code true}。
         *
         * @param autoLoad true 表示自动加载
         * @return this
         */
        public Builder autoLoad(boolean autoLoad) {
            this.autoLoad = autoLoad;
            return this;
        }

        /**
         * 自定义系统提示词模板，默认使用文件系统注册表的模板。
         *
         * @param systemPromptTemplate 自定义模板
         * @return this
         */
        public Builder systemPromptTemplate(SystemPromptTemplate systemPromptTemplate) {
            this.systemPromptTemplate = systemPromptTemplate;
            return this;
        }

        public UnzippedSkillRegistry build() {
            return new UnzippedSkillRegistry(this);
        }
    }
}
