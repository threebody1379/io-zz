package io.zz.agent.agent.message.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工具调用 / 结果：tool_call 阶段填 id / name / arguments，tool_result 阶段补 result
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolContent implements IMessageContent{
    private String id;
    private String name;
    private String arguments;
    private String result;
}
