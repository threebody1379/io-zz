package io.zz.infra.seqno.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.seqno.SeqnoApi;
import io.zz.infra.seqno.codec.CodeRenderer;
import io.zz.infra.seqno.dao.SeqnoLogMapper;
import io.zz.infra.seqno.dao.SeqnoSceneMapper;
import io.zz.infra.seqno.entity.SeqnoLog;
import io.zz.infra.seqno.entity.SeqnoScene;
import io.zz.infra.seqno.service.BeanConverter;
import io.zz.infra.seqno.service.SeqnoSceneService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SeqnoSceneServiceImpl extends ServiceImpl<SeqnoSceneMapper, SeqnoScene> implements SeqnoSceneService {

    private static final int MAX_BATCH = 1000;

    private final BeanConverter beanConverter;
    private final SeqnoSceneMapper sceneMapper;
    private final SeqnoLogMapper logMapper;
    private final CodeRenderer codeRenderer;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        SeqnoScene scene = req.getScene();
        Zssert.checkNonNull(scene, "场景不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkStringNotEmpty(scene.getCode(), "场景编码不能为空");

        if (scene.getId() == null) {
            // 新增时字段完整，校验模板语法与重置周期一致性；局部更新交给 periodKey 运行时兜底
            codeRenderer.validate(scene);
            scene.setCreator(req.getOperator().getOperatorName());
            scene.setCreatorId(req.getOperator().getOperatorId());
            scene.setModifier(req.getOperator().getOperatorName());
            scene.setModifierId(req.getOperator().getOperatorId());
            if (scene.getCurrentValue() == null) {
                scene.setCurrentValue(scene.getSeqStart() == null ? 1L : scene.getSeqStart());
            }
            if (scene.getResetType() == null) {
                scene.setResetType(SeqnoScene.ResetType.NONE);
            }
            if (scene.getStatus() == null) {
                scene.setStatus(EnableEnum.ENABLE);
            }
            // owner 是 JSON 数组，未传时补空数组，避免写入 NULL 导致后续 JSON 查询失效
            if (scene.getOwner() == null) {
                scene.setOwner(List.of());
            }
            save(scene);
        } else {
            // 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(scene, "id");
            scene.setModifier(req.getOperator().getOperatorName());
            scene.setModifierId(req.getOperator().getOperatorId());
            if (nonNullContent) {
                // 编辑同样校验模板/周期：以库中现有配置为基础叠加本次提交字段，避免局部更新绕过校验
                if (scene.getPattern() != null || scene.getDatePattern() != null || scene.getResetType() != null) {
                    SeqnoScene current = getById(scene.getId());
                    Zssert.checkNonNull(current, ResultCode.ENTITY_NOT_FOUND, "发号场景不存在");
                    if (scene.getPattern() != null) {
                        current.setPattern(scene.getPattern());
                    }
                    if (scene.getDatePattern() != null) {
                        current.setDatePattern(scene.getDatePattern());
                    }
                    if (scene.getResetType() != null) {
                        current.setResetType(scene.getResetType());
                    }
                    codeRenderer.validate(current);
                }
                updateById(scene);
            }
        }

        SeqnoSceneDTO upserted = list(ListReq.builder().id(scene.getId()).build()).stream()
                .findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        return UpsertDTO.builder().scene(upserted).build();
    }

    @Override
    public IPage<SeqnoSceneDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<SeqnoScene> wrapper = req.toQueryWrapper();
        IPage<SeqnoScene> page = page(PageConverter.toMybatis(req, SeqnoScene.class), wrapper);

        IPage<SeqnoSceneDTO> res = page.convert(beanConverter::fromScene);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<SeqnoSceneDTO> list(ListReq req) {
        QueryWrapper<SeqnoScene> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<SeqnoSceneDTO> list = list(wrapper).stream()
                .map(beanConverter::fromScene)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(SeqnoScene.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public SeqnoApi.GenerateResp generate(SeqnoApi.GenerateReq req, WebOperator operator, String callerServername) {
        String sceneCode = req.getSceneCode();
        Zssert.checkStringNotEmpty(sceneCode, "场景编码不能为空");
        int count = Optional.ofNullable(req.getCount()).orElse(1);
        Zssert.check(count >= 1, ResultCode.INVALID_PARAMS, "获取数量必须 >= 1");
        Zssert.check(count <= MAX_BATCH, ResultCode.INVALID_PARAMS, "单次获取数量不能超过 " + MAX_BATCH);

        // 行锁，保证同一场景并发发号串行化
        SeqnoScene scene = sceneMapper.selectOne(Wrappers.<SeqnoScene>lambdaQuery()
                .eq(SeqnoScene::getCode, sceneCode)
                .last("limit 1 for update"));
        Zssert.checkNonNull(scene, ResultCode.ENTITY_NOT_FOUND, "发号场景不存在");
        Zssert.check(scene.getStatus() == EnableEnum.ENABLE, ResultCode.INVALID_PARAMS, "发号场景未启用");
        // 调用方服务名（Zz-Servername）须命中场景归属服务；owner 未配置时保持兼容（补充归属后即生效）
        List<String> owners = scene.getOwner();
        if (!CollectionUtils.isEmpty(owners)) {
            Zssert.check(callerServername != null && owners.contains(callerServername),
                    ResultCode.INVALID_PARAMS,
                    "调用方服务 " + callerServername + " 无权获取场景 " + sceneCode + " 的编码");
        }

        LocalDateTime now = LocalDateTime.now();
        String bizDate = codeRenderer.bizDate(scene, now);
        // 周期键变化才归位流水；周期键由模板日期精度与 resetType 共同决定，保证归零时编码前缀已变化
        String periodKey = codeRenderer.periodKey(scene, now);
        if (periodKey != null && !Objects.equals(periodKey, scene.getLastIssueDate())) {
            scene.setCurrentValue(scene.getSeqStart() == null ? 1L : scene.getSeqStart());
            scene.setLastIssueDate(periodKey);
        }

        long start = scene.getCurrentValue();
        int step = scene.getStep() == null ? 1 : scene.getStep();
        long end = start + (long) (count - 1) * step;
        Zssert.check(end < codeRenderer.seqCapacity(scene), ResultCode.INVALID_PARAMS,
                "流水号已达上限，请增大 seq 段位数或调整 seqStart");

        Map<String, Object> params = Optional.ofNullable(req.getParams()).orElse(Map.of());
        List<String> codes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long seq = start + (long) i * step;
            String code = codeRenderer.render(scene, seq, now, params);
            codes.add(code);
            // 每条流水单独落一条记录，便于溯源
            SeqnoLog log = SeqnoLog.builder()
                    .sceneId(scene.getId())
                    .bizDate(bizDate)
                    .seqValue(seq)
                    .generatedCode(code)
                    .creator(operator.getOperatorName())
                    .creatorId(operator.getOperatorId())
                    .build();
            logMapper.insert(log);
        }
        scene.setCurrentValue(end + step);
        sceneMapper.updateById(scene);

        return SeqnoApi.GenerateResp.builder()
                .sceneCode(sceneCode)
                .seqValue(start)
                .bizDate(bizDate)
                .codes(codes)
                .build();
    }

    /**
     * 关联数据一律批量查 + groupingBy，禁止在循环里查库。
     * needSample=true 用与发号相同的渲染器预览示例编码；needLogs=true 回填每个场景的流水（管理端查看）。
     */
    private void assemble(List<SeqnoSceneDTO> records, ListReq req) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        if (BooleanUtils.isTrue(req.getNeedSample())) {
            LocalDateTime now = LocalDateTime.now();
            Map<String, Object> params = Optional.ofNullable(req.getParams()).orElse(Map.of());
            records.forEach(d -> {
                long seq = d.getCurrentValue() == null ? 1L : d.getCurrentValue();
                try {
                    d.setSample(codeRenderer.render(d, seq, now, params));
                } catch (RuntimeException e) {
                    // 预览尽力而为：模板依赖未提供的 param 段时不阻断列表查询
                    log.debug("编码预览失败 scene={}: {}", d.getCode(), e.getMessage());
                }
            });
        }
        if (BooleanUtils.isTrue(req.getNeedLogs())) {
            Set<Long> ids = records.stream().map(SeqnoSceneDTO::getId)
                    .filter(Objects::nonNull).collect(Collectors.toSet());
            List<SeqnoLog> logs = logMapper.selectList(Wrappers.<SeqnoLog>lambdaQuery()
                    .in(SeqnoLog::getSceneId, ids)
                    .last("limit 10000")
                    .orderByAsc(SeqnoLog::getId));
            Map<Long, List<SeqnoLog>> grouped = logs.stream()
                    .collect(Collectors.groupingBy(SeqnoLog::getSceneId));
            records.forEach(d -> d.setLogs(grouped.getOrDefault(d.getId(), List.of())));
        }
    }
}
