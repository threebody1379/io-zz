package io.zz.flow.template.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.template.dao.FormFieldMapper;
import io.zz.flow.template.dao.FormMapper;
import io.zz.flow.template.entity.Form;
import io.zz.flow.template.entity.FormField;
import io.zz.flow.template.service.FormBeanConverter;
import io.zz.flow.template.service.FormService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class FormServiceImpl extends ServiceImpl<FormMapper, Form> implements FormService {

    private final FormBeanConverter beanConverter;
    private final FormFieldMapper formFieldMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Form form = req.getForm();
        Zssert.checkNonNull(form, "表单不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(form.getName(), "表单名称不能为空");

        // 旧值：用于版本变化与特性位叠加
        FormDTO exist = Optional.ofNullable(form.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        // 特性位叠加（基于库中旧值）
        if (!CollectionUtils.isEmpty(req.getEnableFeatures())
                || !CollectionUtils.isEmpty(req.getDisableFeatures())) {
            Long feature = Optional.ofNullable(exist).map(Form::getFeature).orElse(0L);
            feature = BitMask.enableBits(feature, Optional.ofNullable(req.getEnableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            feature = BitMask.disableBits(feature, Optional.ofNullable(req.getDisableFeatures()).orElse(Set.of()).toArray(new BitMask[0]));
            form.setFeature(feature);
        }

        if (form.getId() == null) {
            // 系统生成编码；若前端传入则校验租户内唯一
            if (form.getCode() != null) {
                Zssert.check(count(Wrappers.<Form>lambdaQuery().eq(Form::getCode, form.getCode())) == 0,
                        ResultCode.INVALID_PARAMS, "表单编码[{}]已存在", form.getCode());
            } else {
                form.setCode(IdWorker.getIdStr(Form.class));
            }
            // 版本变化：新建默认 1
            if (form.getVersion() == null) {
                form.setVersion(1);
            }
            form.setCreator(req.getOperator().getOperatorName());
            form.setCreatorId(req.getOperator().getOperatorId());
            form.setModifier(req.getOperator().getOperatorName());
            form.setModifierId(req.getOperator().getOperatorId());
            save(form);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "表单不存在");
            // 版本变化：每次更新自增版本号（编码保持不变，便于追踪同一表单的不同版本）
            form.setVersion(exist.getVersion() + 1);
            form.setCode(exist.getCode());
            form.setModifier(req.getOperator().getOperatorName());
            form.setModifierId(req.getOperator().getOperatorId());
            // 避免除 id 外全 null 导致 SQL 异常
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(form, "id");
            if (nonNullContent) {
                updateById(form);
            }
        }

        // 表单字段：全量同步（删除被移除的字段，新增/更新其余）
        if (req.getFields() != null) {
            syncFields(form.getId(), req.getFields(), req.getOperator());
        }

        FormDTO upserted = list(ListReq.builder().id(form.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().form(upserted).build();
    }

    /**
     * 全量同步表单字段：删除本次未包含的旧字段，新增无 id 的字段，更新有 id 的字段。
     */
    private boolean syncFields(Long formId, List<FormField> fields, io.zz.support.common.web.WebOperator operator) {
        Set<Long> incomingIds = fields.stream().map(FormField::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (!incomingIds.isEmpty()) {
            formFieldMapper.delete(Wrappers.<FormField>lambdaQuery()
                    .eq(FormField::getFormId, formId)
                    .notIn(FormField::getId, incomingIds));
        }

        List<FormField> inserts = fields.stream().filter(p -> p.getId() == null)
                .map(e -> e.toBuilder()
                        .formId(formId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build())
                .collect(Collectors.toList());
        boolean changed = false;
        if (!CollectionUtils.isEmpty(inserts)) {
            formFieldMapper.insert(inserts);
            changed = true;
        }

        List<FormField> updates = fields.stream().filter(p -> p.getId() != null)
                .map(e -> {
                    Zssert.check(e.getFormId() == null || e.getFormId().equals(formId),
                            ResultCode.INVALID_PARAMS, "字段FormId不能跨表单修改");
                    return e.toBuilder()
                            .modifier(operator.getOperatorName())
                            .modifierId(operator.getOperatorId())
                            .build();
                })
                .collect(Collectors.toList());
        if (!CollectionUtils.isEmpty(updates)) {
            formFieldMapper.updateById(updates);
            changed = true;
        }
        return changed;
    }

    @Override
    public IPage<FormDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Form> wrapper = req.toQueryWrapper();
        IPage<Form> page = page(PageConverter.toMybatis(req, Form.class), wrapper);

        IPage<FormDTO> res = page.convert(beanConverter::fromForm);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords());
        return res;
    }

    @Override
    public List<FormDTO> list(ListReq req) {
        QueryWrapper<Form> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<FormDTO> list = list(wrapper).stream()
                .map(beanConverter::fromForm)
                .collect(Collectors.toList());

        assemble(list);
        return list;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Form.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联字段一次性批量查（limit 10000），按表单分组挂到 DTO。
     */
    private void assemble(List<FormDTO> records) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> formIds = records.stream().map(Form::getId).collect(Collectors.toSet());
        Map<Long, List<FormField>> fieldsMap = formFieldMapper.selectList(Wrappers.<FormField>lambdaQuery()
                        .in(FormField::getFormId, formIds)
                        .last("limit 10000")
                        .orderByAsc(FormField::getSort)).stream()
                .collect(Collectors.groupingBy(FormField::getFormId));
        records.forEach(e -> e.setFields(fieldsMap.get(e.getId())));
    }
}
