package io.zz.agent.tool;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 自动扫描容器中带 {@link Tool} 方法的单例 Bean，统一注册为一个 {@link ToolCallbackProvider}，
 * 供 {@link io.zz.agent.tool.controller.InnerToolController#getAllRegisteredTools()} 枚举。
 * <p>
 * Spring AI 不会自动把 {@code @Component} 上的 {@code @Tool} 方法注册成 Model，
 * 这里做统一桥接：新增内置工具类只需标注 {@code @Tool}，无需再手动登记。
 */
@Configuration
public class ToolCallbackConfig {

    @Bean("innerToolCallbackProvider")
    public ToolCallbackProvider innerToolCallbackProvider(ConfigurableApplicationContext applicationContext) {
        ConfigurableListableBeanFactory beanFactory = applicationContext.getBeanFactory();
        List<Object> toolObjects = new ArrayList<>();

        for (String beanName : beanFactory.getBeanDefinitionNames()) {
            // 只扫描单例 Bean，避免提前实例化 request/session 等作用域的 Bean
            String scope = beanFactory.getBeanDefinition(beanName).getScope();
            if (scope != null && !scope.isEmpty() && !"singleton".equals(scope)) {
                continue;
            }
            Class<?> beanType;
            try {
                beanType = beanFactory.getType(beanName);
            }
            catch (Exception e) {
                continue;
            }
            if (beanType == null || !hasToolMethod(beanType)) {
                continue;
            }
            toolObjects.add(beanFactory.getBean(beanName));
        }

        if (toolObjects.isEmpty()) {
            return ToolCallbackProvider.from();
        }
        return MethodToolCallbackProvider.builder()
                .toolObjects(toolObjects.toArray())
                .build();
    }

    private boolean hasToolMethod(Class<?> beanType) {
        boolean[] found = {false};
        ReflectionUtils.doWithMethods(beanType, (Method method) -> found[0] = true,
                (Method method) -> method.isAnnotationPresent(Tool.class));
        return found[0];
    }
}
