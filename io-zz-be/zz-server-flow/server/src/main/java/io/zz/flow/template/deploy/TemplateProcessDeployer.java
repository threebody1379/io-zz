package io.zz.flow.template.deploy;

import io.zz.flow.template.entity.Template;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.isolation.DataIsolationContext;
import io.zz.support.common.isolation.TenantDataIsolation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.DeploymentBuilder;
import org.flowable.engine.repository.ProcessDefinition;
import org.springframework.stereotype.Component;

/**
 * 流程定义部署器：把流程模板的设计产物（bpmnXml）部署到 Flowable 引擎。
 * <p>
 * 部署约定：
 * 1. BPMN 资源名固定为 {@code {code}.bpmn20.xml}，Flowable 仅识别 .bpmn20.xml / .bpmn 后缀；
 * 2. 同一流程编码重复部署时，Flowable 自动递增流程定义版本，调用方据此同步模板 version；
 * 3. 部署成功后若 XML 中找不到可用的 process 定义，则回滚删除该次部署，避免 ACT_RE_* 残留无效版本；
 * 4. 存在租户上下文时按租户部署，避免不同租户同编码流程被 Flowable 当成同一流程的版本。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TemplateProcessDeployer {

    /** Flowable 识别 BPMN 资源的后缀 */
    private static final String BPMN_RESOURCE_SUFFIX = ".bpmn20.xml";

    /** 部署分类：便于在 ACT_RE_DEPLOYMENT 中区分来源 */
    private static final String DEPLOYMENT_CATEGORY = "flow-template";

    /** 资源名中不允许出现的字符（Flowable 以资源名生成部署文件的标识） */
    private static final String ILLEGAL_RESOURCE_CHARS = "[^A-Za-z0-9_.-]";

    private final RepositoryService repositoryService;
    private final BpmnXmlSanitizer xmlSanitizer;

    /**
     * 部署模板的 BPMN 定义。
     *
     * @param template 模板（必须带 bpmnXml；code/name/tenantId 用于部署元数据）
     * @return 部署与流程定义信息（含清洗后的 XML，供调用方回写）
     */
    public DeployResult deploy(Template template) {
        String xml = template.getBpmnXml();
        Zssert.check(StringUtils.isNotBlank(xml), ResultCode.INVALID_PARAMS,
                "流程定义XML不能为空，请先在设计器中保存流程");

        // 设计器删除节点后可能残留悬空连线，部署前先清洗，否则引擎校验失败
        BpmnXmlSanitizer.SanitizeResult sanitized = xmlSanitizer.sanitize(xml);

        Deployment deployment = createDeployment(template, sanitized.xml());
        try {
            ProcessDefinition definition = repositoryService.createProcessDefinitionQuery()
                    .deploymentId(deployment.getId())
                    .singleResult();
            Zssert.checkNonNull(definition, ResultCode.INVALID_PARAMS,
                    "流程定义XML中未找到可部署的流程（process），请检查流程设计是否完整");

            log.info("流程模板[{}]部署成功：deploymentId={}, processDefinitionId={}, version={}",
                    template.getCode(), deployment.getId(), definition.getId(), definition.getVersion());
            return new DeployResult(deployment.getId(), definition.getId(), definition.getKey(),
                    definition.getVersion(), sanitized.xml(), sanitized.changed());
        } catch (RuntimeException e) {
            // 部署已落库但流程定义无效：清理，避免残留无主版本
            deleteQuietly(deployment.getId());
            throw e;
        }
    }

    /** 构建并执行部署（解析失败统一转为业务异常） */
    private Deployment createDeployment(Template template, String xml) {
        String resourceName = resourceName(template);
        try {
            DeploymentBuilder builder = repositoryService.createDeployment()
                    .name(StringUtils.defaultIfBlank(template.getName(), resourceName))
                    .category(DEPLOYMENT_CATEGORY)
                    .addString(resourceName, xml);

            Long tenantId = currentTenantId(template);
            if (tenantId != null) {
                builder.tenantId(String.valueOf(tenantId));
            }
            return builder.deploy();
        } catch (RuntimeException e) {
            // 注意：BPMN 校验异常（org.flowable.bpmn.exceptions.XMLException）
            // 直接继承 RuntimeException，不是 FlowableException，这里必须按 RuntimeException 兜底
            log.warn("流程模板[{}]部署失败", template.getCode(), e);
            throw ResultCode.INVALID_PARAMS.toException("流程定义部署失败：{}", rootMessage(e));
        }
    }

    /** 当前租户：优先取模板记录值，其次取数据隔离上下文 */
    private Long currentTenantId(Template template) {
        if (template.getTenantId() != null) {
            return template.getTenantId();
        }
        return DataIsolationContext.getTenantOpt()
                .map(TenantDataIsolation::getTenantId)
                .orElse(null);
    }

    /** BPMN 资源名：流程编码 + 固定后缀（编码含非法字符时替换为下划线） */
    private static String resourceName(Template template) {
        String code = StringUtils.defaultIfBlank(template.getCode(), "process");
        return code.replaceAll(ILLEGAL_RESOURCE_CHARS, "_") + BPMN_RESOURCE_SUFFIX;
    }

    /** 取异常链中最内层的消息（XML 解析错误通常在 cause 中） */
    private static String rootMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return StringUtils.defaultIfBlank(cause.getMessage(), throwable.getClass().getSimpleName());
    }

    /** 删除部署（失败不影响主流程，仅记录日志） */
    private void deleteQuietly(String deploymentId) {
        try {
            repositoryService.deleteDeployment(deploymentId, true);
            log.warn("已回滚无效的流程部署：deploymentId={}", deploymentId);
        } catch (RuntimeException e) {
            log.error("回滚流程部署失败：deploymentId={}", deploymentId, e);
        }
    }

    /**
     * 部署结果
     *
     * @param deploymentId         Flowable 部署ID
     * @param processDefinitionId  流程定义ID（回写模板 flowableDefId）
     * @param processDefinitionKey 流程定义Key（即 BPMN process id）
     * @param version              流程定义版本（回写模板 version）
     * @param sanitizedXml         实际部署的 XML（已清洗悬空引用）
     * @param xmlChanged           XML 是否被清洗过（为 true 时应回写模板 bpmnXml）
     */
    public record DeployResult(String deploymentId,
                               String processDefinitionId,
                               String processDefinitionKey,
                               int version,
                               String sanitizedXml,
                               boolean xmlChanged) {
    }
}
