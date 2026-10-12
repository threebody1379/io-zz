package io.zz.agent.tool.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.tool.dao.ToolMapper;
import io.zz.agent.tool.entity.Tool;
import io.zz.agent.tool.service.ToolBeanConverter;
import io.zz.agent.tool.service.ToolService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ToolServiceImpl extends ServiceImpl<ToolMapper, Tool> implements ToolService {

    private final ToolBeanConverter beanConverter;

    /**
     * 运行期 ToolCallback 缓存：key=工具 id，value=构造好的 ToolCallback。
     * 加载即回表并通过 {@code Tool.Type#toToolCallback} 构造；工具不存在抛 ENTITY_NOT_FOUND
     * （作为 RuntimeException，getUnchecked 原样透传）。
     * 变更（upsert）后主动 invalidate，保证下次重新构建。
     */
    private final LoadingCache<Long, ToolCallback> toolCallbackCache = CacheBuilder.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(30))
            .maximumSize(10_000)
            .build(new CacheLoader<>() {
                @Override
                public ToolCallback load(Long id) {
                    Tool tool = getById(id);
                    Zssert.checkNonNull(tool, ResultCode.ENTITY_NOT_FOUND, "工具不存在[%s]", id);
                    return tool.getType().toToolCallback(tool);
                }
            });

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Tool tool = req.getTool();
        Zssert.checkNonNull(tool, "工具不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        boolean isChanged;
        if (tool.getId() == null) {
            Zssert.checkNonNull(tool.getType(), "工具类型不能为空");
            Zssert.checkStringNotEmpty(tool.getName(), ResultCode.INVALID_PARAMS, "工具名不能为空");
            Zssert.check(count(Wrappers.<Tool>lambdaQuery()
                            .eq(Tool::getName, tool.getName())
                            .eq(Tool::getType, tool.getType())) == 0,
                    ResultCode.INVALID_PARAMS, "该类型下工具[{}]已存在", tool.getName());
            if (tool.getStatus() == null) {
                tool.setStatus(EnableEnum.ENABLE);
            }
            tool.setCreator(req.getOperator().getOperatorName());
            tool.setCreatorId(req.getOperator().getOperatorId());
            tool.setModifier(req.getOperator().getOperatorName());
            tool.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(tool);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(tool, "id");
            tool.setModifier(req.getOperator().getOperatorName());
            tool.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(tool);
        }

        ToolDTO upserted = list(ListReq.builder().id(tool.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        // 工具配置变更后失效运行期 ToolCallback 缓存，下次 getTools 重新构建
        toolCallbackCache.invalidate(tool.getId());
        return UpsertDTO.builder()
                .tool(upserted)
                .build();
    }

    @Override
    public IPage<ToolDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Tool> wrapper = req.toQueryWrapper();
        IPage<Tool> page = page(PageConverter.toMybatis(req, Tool.class), wrapper);
        return page.convert(beanConverter::fromTool);
    }

    @Override
    public List<ToolDTO> list(ListReq req) {
        QueryWrapper<Tool> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromTool)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Tool.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    public List<ToolCallback> getTools(Set<Long> ids) {
        Zssert.checkNonNull(ids, "工具ID列表不能为空");
        Zssert.check(!ids.isEmpty(), ResultCode.INVALID_PARAMS, "工具ID列表不能为空");
        return ids.stream()
                .map(toolCallbackCache::getUnchecked)
                .collect(Collectors.toList());
    }

    /**
     * 测试用：按 id 取出运行期 ToolCallback 并调用一次，返回原始结果。
     * 入参 params 序列化为 JSON 字符串后传给 {@link ToolCallback#call(String)}。
     */
    @Override
    public ToolService.CallDTO call(ToolService.CallReq req) {
        Zssert.checkNonNull(req.getId(), "工具ID不能为空");
        ToolCallback callback = getTools(Set.of(req.getId())).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        String input = JsonUtil.toJsonString(req.getParams() == null ? Map.of() : req.getParams());
        String result = callback.call(input);
        return ToolService.CallDTO.builder()
                .id(req.getId())
                .result(result)
                .build();
    }
}
