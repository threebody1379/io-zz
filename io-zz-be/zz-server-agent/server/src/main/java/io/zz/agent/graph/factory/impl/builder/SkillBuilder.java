package io.zz.agent.graph.factory.impl.builder;

import com.alibaba.cloud.ai.graph.agent.hook.AgentHook;
import com.alibaba.cloud.ai.graph.agent.hook.skills.SkillsAgentHook;
import com.alibaba.cloud.ai.graph.skills.SkillMetadata;
import com.alibaba.cloud.ai.sandbox.ToolkitInit;
import io.agentscope.runtime.sandbox.box.BaseSandbox;
import io.agentscope.runtime.sandbox.box.Sandbox;
import io.agentscope.runtime.sandbox.manager.SandboxService;
import io.agentscope.runtime.sandbox.manager.fs.local.LocalFileSystemConfig;
import io.zz.agent.agent.entity.AgentSkill;
import io.zz.agent.graph.factory.impl.AbstractAgentFactory;
import io.zz.agent.graph.factory.impl.builder.skill.UnzippedSkillRegistry;
import io.zz.agent.agent.service.AgentSkillService;
import io.zz.agent.config.AgentProperties;
import io.zz.agent.skill.entity.Skill;
import io.zz.agent.skill.service.SkillService;
import io.zz.support.common.enums.EnableEnum;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 智能体技能装配：把 {@link AgentSkillService.AgentSkillDTO}（技能关联）转成技能 hook。
 * <p>
 * 规则：
 * <ul>
 *     <li>按 skillId 查出用户技能 {@link Skill}，把技能包解压目录（{@code upload-dir/uri}）里
 *     SKILL.md 所在目录注册进 {@link UnzippedSkillRegistry}（一个技能对应一个目录）；</li>
 *     <li><b>所有技能共用一个 registry、一个 {@link SkillsAgentHook}</b>：hook 会为每个技能各生成一个
 *     {@code read_skill} 工具，多个 hook 会导致工具重名，故只在注册到至少一个技能时才创建 hook；</li>
 *     <li>技能包内出现 .sh / .py 脚本时回填 {@code hasShell} / {@code hashPython}，并在带 .py 时直接构建沙箱 run_python_code 工具随 SkillHook 返回；</li>
 *     <li>单个技能装配失败（技能被删除、目录不存在、包内没有 SKILL.md 等）只告警跳过，不阻断整个智能体加载。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SkillBuilder {

    /**
     * 技能包内脚本后缀，用于判定 {@link AbstractAgentFactory.SkillHook} 的脚本标记。
     */
    private static final String SHELL_SUFFIX = ".sh";

    private static final String PYTHON_SUFFIX = ".py";

    private final AgentProperties agentProperties;
    private final SkillService skillService;
    private final ObjectProvider<SandboxService> sandboxServiceProvider;

    /**
     * 沙箱容器 key 里的用户维度。
     */
    private static final String SANDBOX_USER = "zz-agent";

    /**
     * 装配智能体技能 hook，实现见 {@link UnzippedSkillRegistry}。
     */
    public AbstractAgentFactory.SkillHook buildHooks(List<AgentSkillService.AgentSkillDTO> skills, String agentCode) {
        List<ResolvedSkill> resolved = resolveSkills(skills);
        if (resolved.isEmpty()) {
            return AbstractAgentFactory.SkillHook.builder()
                    .hooks(List.of())
                    .build();
        }

        UnzippedSkillRegistry.Builder registryBuilder = UnzippedSkillRegistry.builder();
        Map<String, List<Skill.Context>> directoryContexts = new LinkedHashMap<>();
        boolean hasShell = false;
        boolean hasPython = false;
        for (ResolvedSkill rs : resolved) {
            String dir = rs.directory().toString();
            registryBuilder.addSkillDirectory(dir);
            directoryContexts.put(dir, rs.contexts());
            hasShell |= containsScript(rs.directory(), SHELL_SUFFIX);
            hasPython |= containsScript(rs.directory(), PYTHON_SUFFIX);
        }

        UnzippedSkillRegistry registry = registryBuilder.contexts(directoryContexts).build();
        if (registry.size() == 0) {
            log.warn("No available skill loaded for agent, skills: {}", resolved.size());
            return AbstractAgentFactory.SkillHook.builder()
                    .hooks(List.of())
                    .build();
        }

        AgentHook skillsAgentHook = SkillsAgentHook.builder()
                .skillRegistry(registry)
                .build();
        log.info("Built skills hook with {} skill(s): {}", registry.size(),
                registry.listAll().stream().map(SkillMetadata::getName).toList());

        return AbstractAgentFactory.SkillHook.builder()
                .hasShell(hasShell)
                .pythonTool(hasPython ? buildPythonCodeTool(agentCode) : null)
                .hooks(List.of(skillsAgentHook))
                .build();
    }

    /**
     * 解析智能体关联的技能目录（SKILL.md 所在目录），供 graph 侧 hook 与 harness 侧仓库复用。
     * <p>
     * 单个技能解析失败（被删除、目录不存在、无 SKILL.md）只告警跳过，不返回 null 条目。
     */
    public List<Path> resolveSkillDirectories(List<AgentSkillService.AgentSkillDTO> skills) {
        return resolveSkills(skills).stream().map(ResolvedSkill::directory).toList();
    }

    /**
     * 一次性解析技能目录与上下文，避免 buildHooks 与 resolveSkillDirectories 各自查库。
     */
    private List<ResolvedSkill> resolveSkills(List<AgentSkillService.AgentSkillDTO> skills) {
        if (CollectionUtils.isEmpty(skills)) {
            return List.of();
        }
        Set<Long> skillIds = skills.stream()
                .map(AgentSkill::getSkillId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, SkillService.SkillDTO> skillMap = listSkills(skillIds).stream()
                .collect(Collectors.toMap(SkillService.SkillDTO::getId, s -> s, (a, b) -> a));

        List<ResolvedSkill> resolved = new ArrayList<>();
        for (AgentSkillService.AgentSkillDTO agentSkill : skills) {
            SkillService.SkillDTO skill = skillMap.get(agentSkill.getSkillId());
            if (skill == null) {
                continue;
            }
            Path skillDirectory = resolveSkillDirectory(skill);
            if (skillDirectory != null) {
                resolved.add(new ResolvedSkill(skillDirectory, resolveContexts(agentSkill, skill)));
            }
        }
        return resolved;
    }

    private record ResolvedSkill(Path directory, List<Skill.Context> contexts) {
    }

    /**
     * 按 skillId 取启用的技能，查不到的直接忽略（关联数据可能已被清理）。
     */
    private List<SkillService.SkillDTO> listSkills(Set<Long> skillIds) {
        if (CollectionUtils.isEmpty(skillIds)) {
            return List.of();
        }
        return skillService.list(SkillService.ListReq.builder()
                .ids(skillIds)
                .status(EnableEnum.ENABLE)
                .limitSize(skillIds.size())
                .build());
    }

    /**
     * 解析技能生效的上下文：skill 中定义作为基础，agentSkill 上相同 key 的覆盖；
     * agentSkill 没有的 key 仍沿用 skill 上的定义（按 key 合并而非整段替换）。
     */
    private List<Skill.Context> resolveContexts(AgentSkill agentSkill, Skill skill) {
        List<Skill.Context> skillContexts = skill.getContext();
        List<Skill.Context> agentContexts = agentSkill.getContext();
        if (CollectionUtils.isEmpty(agentContexts)) {
            return skillContexts == null ? List.of() : skillContexts;
        }
        if (CollectionUtils.isEmpty(skillContexts)) {
            return agentContexts;
        }

        // key 保序合并：先放 skill 基础，再用 agentSkill 覆盖/追加
        Map<String, Skill.Context> merged = new LinkedHashMap<>();
        skillContexts.forEach(c -> merged.put(c.getKey(), c));
        agentContexts.forEach(c -> merged.put(c.getKey(), c));
        return List.copyOf(merged.values());
    }

    /**
     * 定位技能包中 SKILL.md 所在目录：优先包根目录，其次任意层级（上传校验允许 SKILL.md 位于子目录）。
     *
     * @return SKILL.md 所在目录，无法定位时返回 null
     */
    private Path resolveSkillDirectory(Skill skill) {
        if (StringUtils.isBlank(skill.getUri())) {
            log.warn("Skill[{}] has no uri, skip", skill.getId());
            return null;
        }

        Path root = Paths.get(agentProperties.getSkill().getUploadDir()).toAbsolutePath().normalize();
        Path directory = root.resolve(skill.getUri()).normalize();
        // 防目录穿越：解析后的真实路径必须仍在 upload-dir 内
        if (!directory.startsWith(root)) {
            log.warn("Illegal skill uri[{}] of skill[{}], skip", skill.getUri(), skill.getId());
            return null;
        }
        if (!Files.isDirectory(directory)) {
            log.warn("Skill directory not found: {}, skill[{}]", directory, skill.getId());
            return null;
        }

        Path skillFile = findSkillFile(directory);
        if (skillFile == null) {
            log.warn("{} not found in {}, skill[{}]", UnzippedSkillRegistry.SKILL_FILE_NAME, directory, skill.getId());
            return null;
        }
        return skillFile.getParent();
    }

    private Path findSkillFile(Path directory) {
        Path direct = directory.resolve(UnzippedSkillRegistry.SKILL_FILE_NAME);
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> UnzippedSkillRegistry.SKILL_FILE_NAME.equals(path.getFileName().toString()))
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            log.warn("Failed to scan skill directory {}: {}", directory, e.getMessage());
            return null;
        }
    }

    /**
     * 技能包内是否存在指定后缀的脚本文件。
     */
    private boolean containsScript(Path directory, String suffix) {
        try (Stream<Path> paths = Files.walk(directory)) {
            return paths.anyMatch(path -> Files.isRegularFile(path)
                    && path.getFileName().toString().endsWith(suffix));
        } catch (IOException e) {
            log.warn("Failed to scan scripts in {}: {}", directory, e.getMessage());
            return false;
        }
    }

    /**
     * 给定技能目录列表中是否存在 .py 脚本，供 harness 侧决定是否下发 run_python_code 工具。
     */
    public boolean hasPythonScript(List<Path> skillDirectories) {
        if (CollectionUtils.isEmpty(skillDirectories)) {
            return false;
        }
        return skillDirectories.stream().anyMatch(dir -> containsScript(dir, PYTHON_SUFFIX));
    }

    /**
     * 构建 {@code run_python_code} 工具所需的沙箱，并回包成工具回调。
     * <p>
     * 沙箱句柄本身很轻，只有工具被调用时才会通过 {@link SandboxService} 创建/复用容器
     * （key = 账号ID（框架字段仍名 userId）+ sessionId + sandboxType，同 key 复用同一个容器）。
     * 当前智能体实例在 {@code DefaultAgentLoader} 里按 agentCode 缓存，故暂以 agentCode 作会话维度
     * （与 {@code ShellToolAgentHook} 用 {@code user.dir} 做全局会话一致）；
     * 后续要按会话隔离，需把 tenantId + threadId 带进 agent 构建（或按会话构建 agent）。
     *
     * @return 工具回调；沙箱未启用时返回 null（不阻断智能体加载）
     */
    public ToolCallback buildPythonCodeTool(String agentCode) {
        SandboxService sandboxService = sandboxServiceProvider.getIfAvailable();
        if (sandboxService == null) {
            log.warn("技能包含 python 脚本，但沙箱未启用[{}.sandbox.enabled=false]，跳过 run_python_code 工具",
                    AgentProperties.PREFIX);
            return null;
        }

        // RunPythonTool 只支持 BaseSandbox（type=base，镜像 runtime-sandbox-base）
        Sandbox sandbox = new BaseSandbox(sandboxService, SANDBOX_USER, agentCode, buildFileSystemConfig());
        return ToolkitInit.RunPythonCodeTool(sandbox);
    }


    /**
     * 沙箱文件系统配置：把技能落地目录只读挂载进容器，且容器内路径与宿主机一致，
     * 这样 SKILL.md 里写的绝对路径（含随包脚本）在沙箱里同样可用。
     */
    private LocalFileSystemConfig buildFileSystemConfig() {
        AgentProperties.Sandbox sandbox = agentProperties.getSandbox();
        LocalFileSystemConfig.Builder builder = LocalFileSystemConfig.builder();
        if (!sandbox.isMountSkillDir() || org.springframework.util.StringUtils.hasText(sandbox.getBaseUrl())) {
            // 远端模式下宿主机文件系统不共享，挂载无意义
            return builder.build();
        }

        Path skillsRoot = Paths.get(agentProperties.getSkill().getUploadDir()).toAbsolutePath().normalize();
        if (!Files.isDirectory(skillsRoot)) {
            log.warn("技能落地目录不存在，跳过沙箱只读挂载: {}", skillsRoot);
            return builder.build();
        }
        return builder.addReadonlyMount(skillsRoot.toString(), skillsRoot.toString()).build();
    }
}
