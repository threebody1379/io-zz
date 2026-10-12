package io.zz.agent.harness.factory.impl;

import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.HarnessAgent;
import io.zz.agent.agent.entity.config.HarnessConfig;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.agent.graph.factory.impl.builder.SkillBuilder;
import io.zz.agent.graph.factory.impl.builder.ToolBuilder;
import io.zz.agent.harness.factory.HarnessAgentFactory;
import io.zz.agent.harness.factory.adapter.HarnessSkillRepository;
import io.zz.agent.harness.factory.adapter.MysqlAgentStateStore;
import io.zz.agent.harness.factory.adapter.SpringAiModelAdapter;
import io.zz.agent.harness.factory.adapter.SpringAiToolAdapter;
import io.zz.agent.model.service.ModelSelector;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * HarnessAgent 工厂实现：基于 AgentScope 2.0 {@link HarnessAgent.Builder} 构建运行期智能体。
 * <p>
 * 复用 {@link ModelSelector} 产出的 Spring AI {@link ChatModel}，经 {@link SpringAiModelAdapter}
 * 桥接为 AgentScope {@link Model}。工具 / 技能 / RAG 的接入留待后续阶段
 * （需要将 Spring AI ToolCallback 适配为 AgentScope Toolkit，以及 Skill/RAG 仓库适配）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HarnessAgentFactoryImpl implements HarnessAgentFactory {

    private final ModelSelector modelSelector;
    private final ToolBuilder toolBuilder;
    private final SkillBuilder skillBuilder;
    private final MysqlAgentStateStore mysqlAgentStateStore;

    @Override
    public HarnessAgent build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {
        HarnessConfig harnessConfig = convertConfig(agentDsl.getConfig(), HarnessConfig.class);
        if (harnessConfig == null) {
            throw ResultCode.INVALID_PARAMS.toException("Harness 智能体缺少 config 配置");
        }

        // 1. 模型：Spring AI ChatModel → AgentScope Model
        ChatModel chatModel = modelSelector.getModelByCode(ModelSelector.GetModelReq.builder()
                        .credentialCode(harnessConfig.getCredentialCode())
                        .modelCode(harnessConfig.getModelCode())
                        .build())
                .orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException(
                        "找不到模型[{0}]-[{1}]",
                        harnessConfig.getCredentialCode(), harnessConfig.getModelCode()));

        Model asModel = new SpringAiModelAdapter(chatModel, harnessConfig.getModelCode());

        // 2. 采样参数（透传给 ReActAgent 的 GenerateOptions）
        GenerateOptions generateOptions = buildGenerateOptions(harnessConfig);

        // 3. 组装 HarnessAgent
        HarnessAgent.Builder builder = HarnessAgent.builder()
                .agentId(agentDsl.getCode())
                .name(agentDsl.getCode())
                .description(agentDsl.getDescription())
                .model(asModel)
                .sysPrompt(harnessConfig.getSystemPrompt())
                .maxIters(harnessConfig.getMaxIters() != null ? harnessConfig.getMaxIters() : 10)
                .generateOptions(generateOptions)
                .maxContextTokens(harnessConfig.getMaxContextTokens() != null
                        ? harnessConfig.getMaxContextTokens() : 8000);

        // Workspace 路径
        if (StringUtils.hasText(harnessConfig.getWorkspacePath())) {
            builder.workspace(Path.of(harnessConfig.getWorkspacePath().trim()));
        }

        // 能力开关（HarnessAgent 默认全开，按需关闭）
        if (!harnessConfig.isFilesystemToolsEnabled()) {
            builder.disableFilesystemTools();
        }
        if (!harnessConfig.isShellToolEnabled()) {
            builder.disableShellTool();
        }
        if (!harnessConfig.isMemoryToolsEnabled()) {
            builder.disableMemoryTools().disableMemoryHooks();
        }
        if (harnessConfig.isPlanModeEnabled()) {
            builder.enablePlanMode();
        }
        if (!harnessConfig.isSubagentsEnabled()) {
            builder.disableSubagents();
        }

        // 4. 工具：复用 graph 侧 ToolBuilder 产出 Spring AI ToolCallback，适配为 AgentScope AgentTool
        List<ToolCallback> toolCallbacks = new ArrayList<>(toolBuilder.build(agentDsl.getTools()));

        // 5. 技能：复用 graph 侧 SkillBuilder 解析技能目录，加载为 AgentScope 技能仓库
        List<Path> skillDirectories = skillBuilder.resolveSkillDirectories(agentDsl.getSkills());
        if (!CollectionUtils.isEmpty(skillDirectories)) {
            builder.skillRepository(new HarnessSkillRepository(skillDirectories));
        }

        // 5.1 沙箱 Python 工具：技能含 .py 脚本时复用 graph 侧 SandboxService + BaseSandbox
        if (skillBuilder.hasPythonScript(skillDirectories)) {
            ToolCallback pythonTool = skillBuilder.buildPythonCodeTool(agentDsl.getCode());
            if (pythonTool != null) {
                toolCallbacks.add(pythonTool);
            }
        }

        if (!CollectionUtils.isEmpty(toolCallbacks)) {
            Toolkit toolkit = new Toolkit();
            for (ToolCallback callback : toolCallbacks) {
                toolkit.registerAgentTool(new SpringAiToolAdapter(callback));
            }
            builder.toolkit(toolkit);
        }

        // 6. 状态存储：MySQL 持久化（替代默认 JsonFileAgentStateStore）
        builder.stateStore(mysqlAgentStateStore);

        return builder.build();
    }

    private GenerateOptions buildGenerateOptions(HarnessConfig config) {
        GenerateOptions.Builder builder = GenerateOptions.builder();
        if (config.getTemperature() != null) {
            builder.temperature(toDouble(config.getTemperature()));
        }
        if (config.getTopP() != null) {
            builder.topP(toDouble(config.getTopP()));
        }
        return builder.build();
    }

    private static Double toDouble(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private static <T> T convertConfig(Map<String, Object> config, Class<T> t) {
        if (CollectionUtils.isEmpty(config)) {
            return null;
        }
        return JsonUtil.toObject(JsonUtil.toJsonString(config), t);
    }
}
