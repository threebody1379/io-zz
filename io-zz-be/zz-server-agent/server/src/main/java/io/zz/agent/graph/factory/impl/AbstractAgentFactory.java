package io.zz.agent.graph.factory.impl;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.hook.Hook;
import com.alibaba.cloud.ai.graph.agent.hook.shelltool.ShellToolAgentHook;
import com.alibaba.cloud.ai.graph.agent.tools.ShellTool2;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.mysql.CreateOption;
import com.alibaba.cloud.ai.graph.checkpoint.savers.mysql.MysqlSaver;
import com.alibaba.cloud.ai.graph.serializer.plain_text.jackson.SpringAIJacksonStateSerializer;
import com.google.common.collect.Lists;
import com.zaxxer.hikari.HikariDataSource;
import io.zz.agent.agent.entity.AgentDsl;
import io.zz.agent.agent.entity.config.AgentModelConfig;
import io.zz.agent.graph.factory.AgentFactory;
import io.zz.agent.graph.factory.PropagationContext;
import io.zz.agent.graph.factory.impl.builder.RagHookBuilder;
import io.zz.agent.graph.factory.impl.builder.SkillBuilder;
import io.zz.agent.graph.factory.impl.builder.ToolBuilder;
import io.zz.agent.agent.service.AgentDslService;
import io.zz.agent.model.service.ModelSelector;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.json.JsonUtil;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
public abstract class AbstractAgentFactory implements AgentFactory {

    @Autowired
    private ModelSelector modelSelector;

    @Autowired
    private HikariDataSource hikariDataSource;

    @Autowired
    private ToolBuilder toolBuilder;

    @Autowired
    private SkillBuilder skillBuilder;

    @Autowired
    private RagHookBuilder ragHookBuilder;


    public abstract AgentFactory.AgentDTO build(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config);


    AgentMeta buildAgentMeta(AgentDslService.AgentDslDTO agentDsl, AgentModelConfig modelConfig) {
        ChatModel chatModel = modelSelector.getModelByCode(ModelSelector.GetModelReq.builder()
                .credentialCode(modelConfig.getCredentialCode())
                .modelCode(modelConfig.getModelCode())
                .build()).orElseThrow(() -> ResultCode.ENTITY_NOT_FOUND.toException("找不到模型[]-[]", modelConfig.getCredentialCode(), modelConfig.getModelCode()));

        List<ToolCallback> tools = Lists.newArrayList(toolBuilder.build(agentDsl.getTools()));

        SkillHook skillHook = buildSkillHook(agentDsl);

        // 技能包带 python 脚本时，沙箱里的代码执行工具由 SkillBuilder 随 SkillHook 返回
        ToolCallback pythonTool = skillHook.getPythonTool();
        if (pythonTool != null) {
            tools.add(pythonTool);
        }

        return AgentMeta.builder()
                .chatModel(chatModel)
                .tools(tools)
                .saver(getSaver(agentDsl.getSaverType()))
                .hooks(appendRagHook(skillHook.getHooks(), agentDsl))
                .build();
    }

    /**
     * 装配智能体的全部 Hook：技能 Hook + （绑定知识库时的）两步 RAG Hook。
     * <p>
     * 供未走 {@link #buildAgentMeta} 的编排型工厂（Parallel/Sequential/Loop/Flow 等）复用。
     */
    List<Hook> buildHooks(AgentDslService.AgentDslDTO agentDsl) {
        return appendRagHook(buildSkillHook(agentDsl).getHooks(), agentDsl);
    }

    /**
     * 在既有 Hook 基础上追加两步 RAG Hook（仅当智能体绑定了可用知识库）：
     * 启动前检索一次，再由其 ModelInterceptor 把知识库上下文注入 SystemMessage。
     */
    private List<Hook> appendRagHook(List<Hook> hooks, AgentDslService.AgentDslDTO agentDsl) {
        List<Hook> merged = Lists.newArrayList(hooks);
        ragHookBuilder.buildHooks(agentDsl.getKnowledges(), agentDsl.getCode()).ifPresent(merged::add);
        return merged;
    }

    SkillHook buildSkillHook(AgentDslService.AgentDslDTO agentDsl) {
        SkillHook skillHook = skillBuilder.buildHooks(agentDsl.getSkills(), agentDsl.getCode());
        List<Hook> hooks = Lists.newArrayList(skillHook.getHooks());
        if (skillHook.hasShell && !CollectionUtils.isEmpty(skillHook.getHooks())) {
            ShellToolAgentHook shellHook = ShellToolAgentHook.builder()
                    .shellTool2(ShellTool2.builder(System.getProperty("user.dir")).build())
                    .build();
            hooks.add(shellHook);
        }
        skillHook.setHooks(hooks);
        return skillHook;
    }

    <T> T convertConfig(Map<String, Object> config, Class<T> t) {
        if (CollectionUtils.isEmpty(config)) {
            return null;
        }
        return JsonUtil.toObject(JsonUtil.toJsonString(config), t);
    }

    /**
     * 解析子 Agent 在被父流程（如 LLM 路由）加载时的能力描述覆盖。
     * 父流程通过传播上下文 {@link PropagationContext#getDescription()} 指定专用于路由展示的描述，
     * 覆盖子 Agent 自身 DSL 的 description；未指定时回退到子 Agent 自身 description。
     *
     * @param agentDsl 子 Agent 的 DSL 定义
     * @param config   父流程透传的构建参数
     */
    protected String resolveDescription(AgentDslService.AgentDslDTO agentDsl, Map<String, Object> config) {
        String override = PropagationContext.from(config).getDescription();
        return StringUtils.hasText(override) ? override : agentDsl.getDescription();
    }

    BaseCheckpointSaver getSaver(AgentDsl.SaverType type) {
        if (type == AgentDsl.SaverType.MYSQL) {
            return MysqlSaver.builder()
                    .createOption(CreateOption.CREATE_IF_NOT_EXISTS)
                    .dataSource(hikariDataSource)
                    .stateSerializer(new SpringAIJacksonStateSerializer(OverAllState::new))
                    .build();
        }
        if (type == AgentDsl.SaverType.REDIS) {
            throw new UnsupportedOperationException();
        }

        return new MemorySaver();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SkillHook {
        boolean hasShell = false;
        List<Hook> hooks;
        /**
         * 沙箱 python 代码执行工具：技能含 .py 且沙箱启用时非空
         */
        ToolCallback pythonTool;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgentMeta {
        ChatModel chatModel;
        List<ToolCallback> tools;
        List<Hook> hooks;
        BaseCheckpointSaver saver;
    }
}
