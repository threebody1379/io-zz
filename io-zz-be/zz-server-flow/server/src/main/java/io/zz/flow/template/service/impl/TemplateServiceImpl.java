package io.zz.flow.template.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.template.dao.FormMapper;
import io.zz.flow.template.dao.TemplateCategoryMapper;
import io.zz.flow.template.dao.TemplateMapper;
import io.zz.flow.template.deploy.BpmnXmlSanitizer;
import io.zz.flow.template.deploy.TemplateProcessDeployer;
import io.zz.flow.template.deploy.TemplateProcessDeployer.DeployResult;
import io.zz.flow.template.entity.Form;
import io.zz.flow.template.entity.Template;
import io.zz.flow.template.entity.TemplateCategory;
import io.zz.flow.template.service.TemplateBeanConverter;
import io.zz.flow.template.service.TemplateService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 审批流程定义（模板）维护。
 * <p>
 * 写入约束：
 * 1. categoryId 必填且引用的分类必须存在；formId 可选，传入则引用的表单必须存在；
 * 2. code 租户内唯一，不传由系统生成，创建后不可变；
 * 3. version 新建默认 1，之后随流程定义发布递增，编辑基础信息保持不变；
 * 4. startScope 为 CUSTOM_ORG/CUSTOM_USER 时必须带 dataScopeIds，其余范围清空自定义ID避免脏数据；
 * 5. flowableDefId 由手动发布（/template/deploy）后回写，不暴露给前端编辑；
 *    保存设计（upsert）只落库 bpmnXml，不会触发部署。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TemplateServiceImpl extends ServiceImpl<TemplateMapper, Template> implements TemplateService {

    private final TemplateBeanConverter beanConverter;
    private final TemplateCategoryMapper templateCategoryMapper;
    private final FormMapper formMapper;
    private final TemplateProcessDeployer processDeployer;
    private final BpmnXmlSanitizer xmlSanitizer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Template template = req.getTemplate();
        Zssert.checkNonNull(template, "流程不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(template.getName(), "流程名称不能为空");

        // 旧值：用于编码/版本保持不变与特性位叠加
        TemplateDTO exist = Optional.ofNullable(template.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);
        if (template.getId() != null) {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "流程不存在");
        }

        // 流程分类：必填且必须存在
        Zssert.checkNonNull(template.getCategoryId(), "流程分类不能为空");
        Zssert.check(templateCategoryMapper.selectCount(Wrappers.<TemplateCategory>lambdaQuery()
                        .eq(TemplateCategory::getId, template.getCategoryId())) > 0,
                ResultCode.INVALID_PARAMS, "流程分类不存在");

        // 关联表单：可选，传入则必须存在
        if (template.getFormId() != null) {
            Zssert.check(formMapper.selectCount(Wrappers.<Form>lambdaQuery()
                            .eq(Form::getId, template.getFormId())) > 0,
                    ResultCode.INVALID_PARAMS, "关联表单不存在");
        }

        // 特性位叠加（基于库中旧值）
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Template::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            template.setFeature(feature);
        }

        // 设计器产物先清洗悬空引用（删除节点后残留的连线），保证入库内容可被引擎部署；
        // 先把 XML 规范化，后续与库中值比较时不会因脏数据反复触发重新发布
        if (StringUtils.isNotBlank(template.getBpmnXml())) {
            template.setBpmnXml(xmlSanitizer.sanitize(template.getBpmnXml()).xml());
        }

        // 可发起数据范围：编辑未传时沿用旧值；新建默认 ALL
        Template.StartScopeEnum startScope = Optional.ofNullable(template.getStartScope())
                .orElseGet(() -> Optional.ofNullable(exist)
                        .map(Template::getStartScope)
                        .orElse(Template.StartScopeEnum.ALL));
        template.setStartScope(startScope);
        if (startScope == Template.StartScopeEnum.CUSTOM_ORG
                || startScope == Template.StartScopeEnum.CUSTOM_USER) {
            Zssert.checkNotEmpty(template.getDataScopeIds(), "自定义数据范围不能为空");
        } else if (!CollectionUtils.isEmpty(template.getDataScopeIds())) {
            // 非自定义范围不允许残留自定义范围ID
            template.setDataScopeIds(null);
        }

        if (exist == null) {
            // 编码：租户内唯一；不传由系统生成
            if (template.getCode() != null) {
                Zssert.check(count(Wrappers.<Template>lambdaQuery()
                        .eq(Template::getCode, template.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "流程编码[{}]已存在", template.getCode());
            } else {
                template.setCode(IdWorker.getIdStr(Template.class));
            }
            if (template.getVersion() == null) {
                template.setVersion(1);
            }
            if (template.getPriority() == null) {
                template.setPriority(0);
            }
            if (template.getStatus() == null) {
                template.setStatus(Template.Status.DRAFT);
            }
            template.setCreator(req.getOperator().getOperatorName());
            template.setCreatorId(req.getOperator().getOperatorId());
            template.setModifier(req.getOperator().getOperatorName());
            template.setModifierId(req.getOperator().getOperatorId());
            save(template);
        } else {
            // 编码创建后不可变（同表单约定）
            template.setCode(exist.getCode());
            template.setModifier(req.getOperator().getOperatorName());
            template.setModifierId(req.getOperator().getOperatorId());
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            if (MybatisPlusHelper.nonNullContent(template, "id")) {
                updateById(template);
            }
            // updateById 默认忽略 null 字段，范围ID被清空时需显式落库
            if (!Objects.equals(exist.getDataScopeIds(), template.getDataScopeIds())) {
                lambdaUpdate()
                        .eq(Template::getId, template.getId())
                        .set(Template::getDataScopeIds, template.getDataScopeIds())
                        .set(Template::getModifier, template.getModifier())
                        .set(Template::getModifierId, template.getModifierId())
                        .update();
            }
        }

        // 保存设计只落库，不部署；流程定义统一走 /template/deploy 手动发布
        TemplateDTO upserted = list(ListReq.builder().id(template.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().template(upserted).build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public DeployDTO deploy(DeployReq req) {
        Zssert.checkNonNull(req.getId(), "流程ID不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        Template stored = Optional.ofNullable(getById(req.getId()))
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        Zssert.check(StringUtils.isNotBlank(stored.getBpmnXml()), ResultCode.INVALID_PARAMS,
                "流程尚未设计，请先在设计器中保存流程定义");

        publish(stored, req.getOperator());

        TemplateDTO deployed = list(ListReq.builder().id(stored.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
        return DeployDTO.builder().template(deployed).build();
    }

    /**
     * 部署模板当前的 BPMN 定义，并回写流程定义ID与版本。
     * <p>
     * 仅由发布接口（/template/deploy）调用；保存设计（upsert）不会触发部署，
     * 因此 XML 的每次修改都需要显式发布才会生效。
     */
    private void publish(Template template, WebOperator operator) {
        DeployResult result = processDeployer.deploy(template);
        // updateById 会忽略 null 且无法表达“版本同步”，这里显式更新部署产物字段
        var update = lambdaUpdate()
                .eq(Template::getId, template.getId())
                .set(Template::getFlowableDefId, result.processDefinitionId())
                .set(Template::getVersion, result.version())
                .set(Template::getModifier, operator.getOperatorName())
                .set(Template::getModifierId, operator.getOperatorId());
        // 清洗过悬空引用时回写，保证库中 XML 与已部署定义一致（设计器下次加载即可正常显示）
        if (result.xmlChanged()) {
            update.set(Template::getBpmnXml, result.sanitizedXml());
        }
        update.update();
    }

    @Override
    public IPage<TemplateDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Template> wrapper = req.toQueryWrapper();
        IPage<Template> page = page(PageConverter.toMybatis(req, Template.class), wrapper);
        return page.convert(beanConverter::fromTemplate);
    }

    @Override
    public List<TemplateDTO> list(ListReq req) {
        QueryWrapper<Template> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromTemplate)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Template.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }
}
