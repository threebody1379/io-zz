package io.zz.flow.controller;

import lombok.RequiredArgsConstructor;
import org.flowable.engine.RepositoryService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 流程引擎探测接口（脚手架占位，验证 Flowable 已注入并连通）。
 * 后续流程定义 / 实例 / 任务等能力在此包下扩展。
 */
@RestController
@RequestMapping("/flow")
@RequiredArgsConstructor
public class FlowController {

    private final RepositoryService repositoryService;

    @PostMapping("/ping")
    public Map<String, Object> ping() {
        return Map.of(
                "ok", true,
                "deploymentCount", repositoryService.createDeploymentQuery().count(),
                "processDefinitionCount", repositoryService.createProcessDefinitionQuery().count());
    }
}
