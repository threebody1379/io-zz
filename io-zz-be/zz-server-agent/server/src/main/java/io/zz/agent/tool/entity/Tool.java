package io.zz.agent.tool.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.agent.tool.service.callback.HttpToolCallback;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.springframework.ai.tool.ToolCallback;

import com.baomidou.mybatisplus.annotation.TableField;

import java.util.Map;

/**
 * 用户自定义工具（目前仅支持 HTTP 类型）。
 * <p>
 * 类型相关配置统一落到 {@link #config} JSON 列：HTTP 类型约定携带
 * url / method / headers / body 等键；后续新增类型时仅扩展 config 内容，不新增列。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tool", autoResultMap = true)
public class Tool extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 工具名，租户内按 (name, type) 唯一。
     */
    private String name;

    /**
     * 简介：列表页对外展示的一句话描述。
     */
    private String description;

    /**
     * 工具类型。
     */
    private Type type;

    /**
     * 类型相关配置（JSON）。HTTP 类型存放 url / method / headers / body。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> config;

    /**
     * 入参 JSON Schema。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> inputSchema;

    /**
     * 出参 JSON Schema。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> outputSchema;

    /**
     * 状态：ENABLE / DISABLE。
     */
    private EnableEnum status;

    /**
     * 工具类型。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        HTTP("HTTP 调用") {
            @Override
            public ToolCallback toToolCallback(Tool tool) {
                return new HttpToolCallback(tool);
            }
        },
        ;

        private final String desc;

        /**
         * 由工具定义构造运行期 {@link ToolCallback}。
         * 新增类型时：在 {@link Tool} 约定好对应的 config 结构；新增一个继承
         * {@link io.zz.agent.tool.service.callback.AbstractToolCallback} 的回调类（构造时把
         * name / description / inputSchema 交给 {@code super(...)}，仅实现 {@code call} 执行逻辑），
         * 再在此追加常量并重写本方法指向它。工具名 / inputSchema 的规整由基类统一处理，
         * 不会在 Service 中堆积类型分支与构建代码。
         */
        public abstract ToolCallback toToolCallback(Tool tool);
    }
}
