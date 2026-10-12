package io.zz.agent.tool.inner;

import io.zz.infra.email.api.EmailApi;
import io.zz.support.common.cloud.ConfigClient;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class InnerSystemTools {
    private final AppRuntime appRuntime;
    private final EmailApi emailApi;
    private final ConfigClient configClient;

    @Tool(description = "获取当前系统信息")
    public AppRuntime getEnv() {
        return appRuntime;
    }

    @Tool(description = "获取当前系统时间")
    public LocalDateTime getCurrentTime() {
        return LocalDateTime.now();
    }

    @Tool(description = "发送邮件")
    public void sendEmail(@ToolParam(
                                  description = "收件人") Set<String> recipients,
                          @ToolParam(required = false,
                                  description = "主题") String subject,
                          @ToolParam(required = true,
                                  description = "邮件模板参数, 系统邮件只有一个参数content, eg: {'content':'邮件内容全文'}") Map<String, Object> params) {
        String code = configClient.getConfig("agent.tool.inner.email.code", String.class);
        Zssert.checkStringNotEmpty(code, "系统邮件编码为空");
        emailApi.asyncSend(EmailApi.SendReq.builder()
                .code(code)
                .recipients(recipients)
                .subject(subject)
                .params(params)
                .bizType("AGENT_INNER_TOOL")
                .build());

    }

}
