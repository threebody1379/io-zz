package io.zz.flow.template.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.flow.template.dao.FormItemMapper;
import io.zz.flow.template.dao.FormMapper;
import io.zz.flow.template.entity.Form;
import io.zz.flow.template.entity.FormItem;
import io.zz.flow.template.service.TemplateBeanConverter;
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

    private final TemplateBeanConverter beanConverter;
    private final FormItemMapper formItemMapper;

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

        // 表单条目：类型白名单校验 + 全量同步（删除被移除的条目，新增/更新其余）
        if (req.getItems() != null) {
            for (FormItem item : req.getItems()) {
                Zssert.check(FormItem.Type.isSupported(item.getType()),
                        ResultCode.INVALID_PARAMS, "不支持的表单条目类型: " + item.getType());
            }
            syncFields(form.getId(), req.getItems(), req.getOperator());
        }

        FormDTO upserted = list(ListReq.builder().id(form.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().form(upserted).build();
    }

    /**
     * 全量同步表单条目：以 code 为自然键做增量。
     * <p>
     * 设计器回传的条目不带数据库 id，故放弃按 id 增量（会导致 (form_id, code) 唯一键冲突，
     * 第二次保存直接失败）。改为：查本表单现有 code→id 映射，命中的做 update（回填 id），
     * 未命中的 insert，库中不在本次 code 集合内的旧条目删除。重命名字段（code 变化）自然表现为删旧增新。
     */
    private boolean syncFields(Long formId, List<FormItem> items, io.zz.support.common.web.WebOperator operator) {
        // 现有条目：code -> id
        Map<String, Long> existingCodeToId = formItemMapper.selectList(
                        Wrappers.<FormItem>lambdaQuery().eq(FormItem::getFormId, formId))
                .stream()
                .filter(e -> e.getCode() != null)
                .collect(Collectors.toMap(FormItem::getCode, FormItem::getId, (a, b) -> b));

        boolean changed = false;
        // 删除本次未包含的旧条目
        if (!existingCodeToId.isEmpty()) {
            Set<String> incomingCodes = items.stream()
                    .map(FormItem::getCode)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Set<String> toDelete = existingCodeToId.keySet().stream()
                    .filter(c -> !incomingCodes.contains(c))
                    .collect(Collectors.toSet());
            if (!toDelete.isEmpty()) {
                formItemMapper.delete(Wrappers.<FormItem>lambdaQuery()
                        .eq(FormItem::getFormId, formId)
                        .in(FormItem::getCode, toDelete));
                changed = true;
            }
        }

        for (FormItem item : items) {
            Zssert.check(item.getFormId() == null || item.getFormId().equals(formId),
                    ResultCode.INVALID_PARAMS, "字段FormId不能跨表单修改");
            if (item.getCode() != null && existingCodeToId.containsKey(item.getCode())) {
                // 更新既有条目：回填 id，刷新可变更字段
                FormItem update = item.toBuilder()
                        .id(existingCodeToId.get(item.getCode()))
                        .formId(formId)
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build();
                formItemMapper.updateById(update);
            } else {
                // 新增条目
                FormItem insert = item.toBuilder()
                        .formId(formId)
                        .creator(operator.getOperatorName())
                        .creatorId(operator.getOperatorId())
                        .modifier(operator.getOperatorName())
                        .modifierId(operator.getOperatorId())
                        .build();
                formItemMapper.insert(insert);
            }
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
        Map<Long, List<FormItem>> itemsMap = formItemMapper.selectList(Wrappers.<FormItem>lambdaQuery()
                        .in(FormItem::getFormId, formIds)
                        .last("limit 10000")
                        .orderByAsc(FormItem::getSort)).stream()
                .collect(Collectors.groupingBy(FormItem::getFormId));
        records.forEach(e -> e.setItems(itemsMap.get(e.getId())));
    }
}
