package io.zz.agent.agent.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.agent.agent.entity.config.A2aConfig;
import io.zz.agent.agent.entity.config.FlowConfig;
import io.zz.agent.agent.entity.config.HarnessConfig;
import io.zz.agent.agent.entity.config.IAgentConfig;
import io.zz.agent.agent.entity.config.LlmRoutingConfig;
import io.zz.agent.agent.entity.config.LoopConfig;
import io.zz.agent.agent.entity.config.ParallelConfig;
import io.zz.agent.agent.entity.config.ReActConfig;
import io.zz.agent.agent.entity.config.SequentialConfig;
import io.zz.agent.agent.entity.config.SupervisorConfig;
import io.zz.agent.graph.factory.impl.A2aAgentFactory;
import io.zz.agent.graph.factory.impl.FlowAgentFactory;
import io.zz.agent.graph.factory.impl.LlmRoutingAgentFactory;
import io.zz.agent.graph.factory.impl.LoopAgentFactory;
import io.zz.agent.graph.factory.impl.ParallelAgentFactory;
import io.zz.agent.graph.factory.impl.ReactAgentFactory;
import io.zz.agent.graph.factory.impl.SequentialAgentFactory;
import io.zz.agent.graph.factory.impl.SupervisorAgentFactory;
import io.zz.agent.harness.factory.impl.HarnessAgentFactoryImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.support.utils.BitMask;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.lang.reflect.Field;
import java.util.*;

/**
 * 智能体配置主表：描述"用哪个模型、以什么形态、挂哪些技能与工具"。
 * <p>
 * 关联关系：一个智能体挂 N 个技能（{@link AgentSkill}）与 N 个工具（{@link AgentTool}）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "agent", autoResultMap = true)
public class AgentDsl extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 智能体编码，租户内唯一；作为运行时加载标识（AgentFactory#load 用它取配置），创建后不可修改
     */
    private String code;

    /**
     * 智能体名称
     */
    private String name;

    /**
     * 智能体类型
     */
    private Type type;

    /**
     * 简介：列表页对外展示的一句话描述
     */
    private String description;

    /**
     * 头像/图标地址
     */
    private String avatar;

    /**
     * 扩展配置：随 {@link #type} 而异的参数（各 AgentDsl 形态的私有参数都放这里，避免主表字段膨胀）。
     * <p>
     * 需要本地大模型的形态（ReAct / LLM 路由 / Supervisor）将其模型相关字段
     * （systemPrompt / credentialCode / modelCode / temperature / topP）放在各自的 {@code *Config} 中，
     * 而非主表；其它形态（如 Loop / Parallel）无需这些字段。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /**
     * 会话记忆（CheckpointSaver）存储介质
     */
    private SaverType saverType;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 智能体形态，对齐 SAA AgentDsl Framework 提供的编排能力。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        REACT("ReAct 智能体", ReactAgentFactory.class, ReActConfig.class, false),
        SEQUENTIAL("顺序执行", SequentialAgentFactory.class, SequentialConfig.class, true),
        FLOW("工作流", FlowAgentFactory.class, FlowConfig.class, true),
        PARALLEL("并行执行", ParallelAgentFactory.class, ParallelConfig.class, true),
        LLM_ROUTING("LLM 路由", LlmRoutingAgentFactory.class, LlmRoutingConfig.class, true),
        SUPERVISOR("Supervisor 多智能体", SupervisorAgentFactory.class, SupervisorConfig.class, true),
        LOOP("循环", LoopAgentFactory.class, LoopConfig.class, true),
        A2A("A2A 远程智能体", A2aAgentFactory.class, A2aConfig.class, false),
        HARNESS("Harness 智能体(AgentScope)", HarnessAgentFactoryImpl.class, HarnessConfig.class, false),
        ;

        private final String desc;
        /**
         * 构建运行期 Agent 的工厂实现类。
         * graph 侧工厂实现 {@code graph.factory.AgentFactory}，harness 侧工厂实现
         * {@code harness.factory.HarnessAgentFactory}，两者无共同父类，故此处用 {@code Class<?>}。
         * 各 Loader 按 {@link #type} 自行路由到对应的工厂接口。
         */
        private final Class<?> factory;
        private final Class<? extends IAgentConfig> configClass;
        /**
         * 是否组合（编排）智能体：true 表示本形态会调度子智能体（含顺序/并行/路由/主管/循环/工作流），
         * false 表示叶子形态（ReAct / A2A 远程），自身直接产出结果、无下层子智能体。
         */
        private final boolean composite;

       public List<Map<String, Object>> getConfigFields() {
            List<Map<String, Object>> fields = new ArrayList<>();
            Class<?> clazz = configClass;
            while (clazz != null && clazz != Object.class) {
                for (Field field : clazz.getDeclaredFields()) {
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("name", field.getName());
                    meta.put("type", field.getType().getSimpleName());
                    if (field.getType().isEnum()) {
                        meta.put("values", Arrays.stream(field.getType().getEnumConstants())
                                .map(Object::toString).toList());
                    }
                    fields.add(meta);
                }
                clazz = clazz.getSuperclass();
            }
            return fields;
        }
    }

    /**
     * 会话记忆存储介质。
     */
    @Getter
    @AllArgsConstructor
    public enum SaverType {
        MYSQL("MySQL"),
        REDIS("Redis"),
        ;

        private final String desc;
    }

    /**
     * 特性位：不要加 boolean 字段，统一用 feature + BitMask 枚举。mask 从 1L &lt;&lt; 0 起递增。
     */
    @Getter
    @AllArgsConstructor
    public enum Feature implements BitMask {
        ;

        private final long mask;
        private final String desc;
    }
}
