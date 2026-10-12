package io.zz.agent.tool.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.zz.support.common.web.req.IPageReq;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.compress.utils.Lists;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Slf4j
@RestController
@RequestMapping("/tools/inner")
@RequiredArgsConstructor
public class InnerToolController {

    @Autowired
    @Qualifier("innerToolCallbackProvider")
    private ToolCallbackProvider innerToolCallbackProviders;

    private final List<ToolInfo> innerTools = Lists.newArrayList();

    @PostConstruct
    public void setup() {
        ToolCallback[] callbacks = innerToolCallbackProviders.getToolCallbacks();
        for (ToolCallback callback : callbacks) {
            String toolName = callback.getToolDefinition().name();
            String desc = callback.getToolDefinition().description();
            String inputSchema = callback.getToolDefinition().inputSchema().toString();
            innerTools.add(new ToolInfo(toolName, desc, inputSchema, innerToolCallbackProviders.getClass().getSimpleName()));
        }
    }

    /**
     * 分页获取项目中全部已注册工具（内置+自定义+第三方扩展）。
     * <p>
     * 工具来源于容器内的 {@link ToolCallbackProvider}，数据在内存中，这里对聚合结果模拟分页。
     */
    @PostMapping("/page")
    public IPage<ToolInfo> page(@RequestBody PageReq req) {

        int current = Optional.ofNullable(req.getPage()).orElse(IPageReq.DEFAULT_PAGE_NUMBER);
        int size = Math.min(Optional.ofNullable(req.getPageSize()).orElse(IPageReq.DEFAULT_PAGE_SIZE), IPageReq.MAX_PAGE_SIZE);

        long from = Math.max((long) (current - 1) * size, 0L);
        int to = (int) Math.min(from + size, innerTools.size());
        List<ToolInfo> records = from >= innerTools.size() ? List.of() : new ArrayList<>(innerTools.subList((int) from, to));

        Page<ToolInfo> page = new Page<>(current, size);
        page.setTotal(innerTools.size());
        page.setRecords(records);
        return page;
    }

    /**
     * 分页参数：与其它模块的 Service.PageReq 保持一致（page/pageSize/sort）。
     */
    @Data
    static class PageReq implements IPageReq {
        private Integer page;
        private Integer pageSize;
        private List<String> sort;
    }

    public record ToolInfo(
            String toolName,
            String description,
            String inputJsonSchema,
            String providerClass
    ) {

    }
}
