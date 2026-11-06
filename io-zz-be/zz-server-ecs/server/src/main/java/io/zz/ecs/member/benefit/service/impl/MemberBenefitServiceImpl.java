package io.zz.ecs.member.benefit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.ecs.member.benefit.dao.MemberBenefitMapper;
import io.zz.ecs.member.benefit.dao.MemberBenefitRuleMapper;
import io.zz.ecs.member.benefit.entity.MemberBenefit;
import io.zz.ecs.member.benefit.entity.MemberBenefitRule;
import io.zz.ecs.member.benefit.event.inner.MemberBenefitEventCode;
import io.zz.ecs.member.benefit.event.inner.payload.MemberBenefitUpsertedPayload;
import io.zz.ecs.member.benefit.processor.ShipProcessor;
import io.zz.ecs.member.benefit.processor.UseProcessor;
import io.zz.ecs.member.benefit.service.BeanConverter;
import io.zz.ecs.member.benefit.service.MemberBenefitService;
import io.zz.ecs.member.core.entity.MemberLog;
import io.zz.ecs.member.core.service.MemberLogService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 会员权益：按权益规则发放给会员的权益实例的增改查统计。
 * 发放时固化规则快照，规则后续变更不会追溯影响已发放权益。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberBenefitServiceImpl extends ServiceImpl<MemberBenefitMapper, MemberBenefit>
        implements MemberBenefitService {

    /** 批量装配变更日志的上限：一次 IN 查完当前页全部权益，避免无界查询 */
    private static final int LOG_BATCH_LIMIT = 10000;

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final MemberBenefitRuleMapper memberBenefitRuleMapper;
    private final MemberLogService memberLogService;
    /** 延迟查找处理器：处理器会回调本 Service 的 upsert，构造器直接注入会形成循环依赖 */
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MemberBenefit benefit = req.getBenefit();
        Zssert.checkNonNull(benefit, "会员权益不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        MemberBenefitDTO exist = Optional.ofNullable(benefit.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (benefit.getId() == null) {
            Zssert.checkNonNull(benefit.getMemberId(), "会员ID不能为空");
            Zssert.checkNonNull(benefit.getRuleId(), "权益规则ID不能为空");
            MemberBenefitRule rule = memberBenefitRuleMapper.selectById(benefit.getRuleId());
            Zssert.checkNonNull(rule, ResultCode.ENTITY_NOT_FOUND, "权益规则不存在");
            Zssert.check(rule.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "权益规则已禁用，不能发放");

            // 规则快照 + 缺省值：均已由后端填充，不接收前端传入
            benefit.setCode(generateUniqueCode());
            benefit.setName(rule.getName());
            benefit.setType(Optional.ofNullable(rule.getType()).map(Enum::name).orElse(""));
            benefit.setConfig(rule.getConfig());
            benefit.setSource(Optional.ofNullable(benefit.getSource()).orElse(MemberBenefit.Source.MANUAL));
            benefit.setStatus(Optional.ofNullable(benefit.getStatus()).orElse(MemberBenefit.Status.AVAILABLE));
            benefit.setTotalCount(Optional.ofNullable(benefit.getTotalCount())
                    .orElse(Optional.ofNullable(rule.getUseLimit()).orElse(0)));
            benefit.setUsedCount(Optional.ofNullable(benefit.getUsedCount()).orElse(0));
            benefit.setGrantTime(Optional.ofNullable(benefit.getGrantTime()).orElse(LocalDateTime.now()));
            benefit.setEffectiveTime(Optional.ofNullable(benefit.getEffectiveTime()).orElse(benefit.getGrantTime()));
            if (benefit.getExpireTime() == null && rule.getValidDays() != null && rule.getValidDays() > 0) {
                benefit.setExpireTime(benefit.getEffectiveTime().plusDays(rule.getValidDays()));
            }
            Zssert.isTrue(benefit.getTotalCount() >= 0, "可使用总次数不能小于0");
            Zssert.isTrue(benefit.getUsedCount() >= 0, "已使用次数不能小于0");
            Zssert.isTrue(benefit.getExpireTime() == null
                            || !benefit.getExpireTime().isBefore(benefit.getEffectiveTime()),
                    "失效时间不能早于生效时间");

            benefit.setCreator(req.getOperator().getOperatorName());
            benefit.setCreatorId(req.getOperator().getOperatorId());
            benefit.setModifier(req.getOperator().getOperatorName());
            benefit.setModifierId(req.getOperator().getOperatorId());
            if (benefit.getOrgId() == null) {
                benefit.setOrgId(req.getOperator().getOperatorOrgId());
                benefit.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(benefit);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "会员权益不存在");
            // 会员 / 规则 / 编码 / 快照均为发放时固化，不允许修改
            Zssert.check(benefit.getMemberId() == null, ResultCode.INVALID_PARAMS, "所属会员不能修改");
            Zssert.check(benefit.getRuleId() == null, ResultCode.INVALID_PARAMS, "权益规则不能修改");
            Zssert.check(benefit.getCode() == null, ResultCode.INVALID_PARAMS, "权益编码不能修改");
            Zssert.isTrue(benefit.getTotalCount() == null || benefit.getTotalCount() >= 0,
                    "可使用总次数不能小于0");
            Zssert.isTrue(benefit.getUsedCount() == null || benefit.getUsedCount() >= 0,
                    "已使用次数不能小于0");
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(benefit, "id");
            benefit.setModifier(req.getOperator().getOperatorName());
            benefit.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(benefit);
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<MemberBenefit> nullUpdater = Wrappers.<MemberBenefit>update()
                        .eq("id", benefit.getId());
                req.getUpdateNullFields().forEach(field -> nullUpdater.set(EntityColumnUtils.columnOf(MemberBenefit.class, field), null));
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        MemberBenefitDTO upserted = list(ListReq.builder().id(benefit.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 领域通用日志由 MemberBenefitHandler 消费本事件后写入（按字段 diff 生成摘要）
            eventProducer.send(MemberBenefitEventCode.MEMBER_BENEFIT_UPSERTED,
                    MemberBenefitUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .scene(req.getScene())
                            .eventId(UUIDBuilder.generateLongUuid())
                            .build());
        }
        return UpsertDTO.builder()
                .benefit(upserted)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ShipProcessor.ShipResult ship(ShipReq req) {
        Zssert.checkNonNull(req, "发放请求不能为空");
        Zssert.checkNonNull(req.getMemberId(), "会员ID不能为空");
        Zssert.checkNonNull(req.getRuleId(), "权益规则ID不能为空");
        MemberBenefit.Source source = Optional.ofNullable(req.getSource()).orElse(MemberBenefit.Source.MANUAL);
        WebOperator operator = Optional.ofNullable(req.getOperator()).orElse(WebOperator.SYS);

        // 发放依据必须是启用的规则（与 upsert 新增分支保持一致）
        MemberBenefitRule rule = memberBenefitRuleMapper.selectById(req.getRuleId());
        Zssert.checkNonNull(rule, ResultCode.ENTITY_NOT_FOUND, "权益规则不存在");
        Zssert.check(rule.getStatus() == EnableEnum.ENABLE,
                ResultCode.INVALID_PARAMS, "权益规则已禁用，不能发放");
        Zssert.checkNonNull(rule.getType(), ResultCode.INVALID_PARAMS, "权益规则类型不能为空");

        // 幂等：同一会员 + 规则 + 来源单号视为同一次发放，直接返回已有权益
        if (StringUtils.hasText(req.getSourceNo())) {
            MemberBenefitDTO exist = list(ListReq.builder()
                            .memberId(req.getMemberId())
                            .ruleId(req.getRuleId())
                            .sourceNo(req.getSourceNo())
                            .limitSize(1)
                            .build())
                    .stream().findFirst().orElse(null);
            if (exist != null) {
                return ShipProcessor.ShipResult.success(exist);
            }
        }

        // 运行时查找处理器：默认实现兜底，后续特定类型的实现按 order 优先
        ShipProcessor processor = applicationContext.getBeansOfType(ShipProcessor.class).values().stream()
                .filter(e -> e.supports(rule.getType()))
                .min(Comparator.comparingInt(ShipProcessor::order))
                .orElse(null);
        Zssert.checkNonNull(processor, ResultCode.INVALID_PARAMS,
                "权益类型[" + rule.getType().getDesc() + "]暂无发放处理器");

        ShipProcessor.ShipContext context = ShipProcessor.ShipContext.builder()
                .memberId(req.getMemberId())
                .rule(rule)
                .source(source)
                .sourceNo(req.getSourceNo())
                .grantTime(req.getGrantTime())
                .summary(req.getSummary())
                .remark(req.getRemark())
                .operator(operator)
                .build();
        context.check();
        return processor.ship(context);
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UseProcessor.UseResult use(UseReq req) {
        Zssert.checkNonNull(req, "核销请求不能为空");
        Zssert.checkStringNotEmpty(req.getBizNo(), ResultCode.INVALID_PARAMS, "核销业务单号不能为空");
        Zssert.check(req.getBenefitId() != null || StringUtils.hasText(req.getCode()),
                ResultCode.INVALID_PARAMS, "权益ID或核销凭证码不能为空");
        int count = Optional.ofNullable(req.getCount()).orElse(1);
        Zssert.isTrue(count > 0, "核销次数必须大于0");
        WebOperator operator = Optional.ofNullable(req.getOperator()).orElse(WebOperator.SYS);
        String operatorName = Optional.ofNullable(operator.getOperatorName()).orElse("系统");
        Long operatorId = Optional.ofNullable(operator.getOperatorId()).orElse(0L);

        // 幂等：核销业务单号落成 member_log.event_id（USE:<bizNo> 前缀，与 MQ eventId 区分）。
        // 复用全域日志的 event_id 唯一键，既留痕又防重复，不另建核销流水表。
        String useEventId = "USE:" + req.getBizNo();
        MemberLog usedLog = memberLogService.list(MemberLogService.ListReq.builder()
                        .eventId(useEventId)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
        if (usedLog != null) {
            MemberBenefitDTO benefit = list(ListReq.builder().id(usedLog.getRefId()).limitSize(1).build())
                    .stream().findFirst().orElse(null);
            return UseProcessor.UseResult.success(benefit, "核销业务单号已处理，幂等返回");
        }

        // 行锁加载权益：并发核销串行执行，防止超出 totalCount
        MemberBenefit benefit = lambdaQuery()
                .eq(req.getBenefitId() != null, MemberBenefit::getId, req.getBenefitId())
                .eq(req.getBenefitId() == null, MemberBenefit::getCode, req.getCode())
                .last("limit 1 for update")
                .list()
                .stream().findFirst().orElse(null);
        Zssert.checkNonNull(benefit, ResultCode.ENTITY_NOT_FOUND, "会员权益不存在");

        LocalDateTime now = LocalDateTime.now();
        Zssert.check(benefit.getStatus() == MemberBenefit.Status.AVAILABLE,
                ResultCode.INVALID_PARAMS, "权益状态不可用，不能核销");
        Zssert.check(benefit.getEffectiveTime() == null || !now.isBefore(benefit.getEffectiveTime()),
                ResultCode.INVALID_PARAMS, "权益尚未生效");
        Zssert.check(benefit.getExpireTime() == null || !now.isAfter(benefit.getExpireTime()),
                ResultCode.INVALID_PARAMS, "权益已过期");
        int total = Optional.ofNullable(benefit.getTotalCount()).orElse(0);
        int used = Optional.ofNullable(benefit.getUsedCount()).orElse(0);
        // totalCount = 0 表示不限次数
        Zssert.check(total <= 0 || used + count <= total,
                ResultCode.INVALID_PARAMS, "权益可使用次数不足");

        // 运行时查找处理器：默认实现兜底，后续特定类型的实现按 order 优先
        UseProcessor processor = applicationContext.getBeansOfType(UseProcessor.class).values().stream()
                .filter(e -> e.supports(benefit))
                .min(Comparator.comparingInt(UseProcessor::order))
                .orElse(null);
        Zssert.checkNonNull(processor, ResultCode.INVALID_PARAMS,
                "权益类型[" + benefit.getType() + "]暂无核销处理器");

        UseProcessor.UseContext context = UseProcessor.UseContext.builder()
                .benefit(benefit)
                .count(count)
                .summary(req.getSummary())
                .remark(req.getRemark())
                .operator(operator)
                .build();
        context.check();
        UseProcessor.UseResult result = processor.use(context);
        Zssert.check(result != null && Boolean.TRUE.equals(result.getSuccess())
                        && result.getBenefit() != null,
                ResultCode.INVALID_PARAMS, "权益核销失败：{}",
                result == null ? "无核销结果" : result.getMsg());

        // 核销留痕与幂等同事务：复用 member_log 的 event_id 唯一键（USE:<bizNo>），不另建流水表。
        // 门店 / 次数 / usedCount 前后值 / 操作人写进 content，字段级变更日志仍由事件 handler 自动补写。
        int usedAfter = Optional.ofNullable(result.getBenefit().getUsedCount()).orElse(used + count);
        String content = "核销 " + count + " 次，业务单号 " + req.getBizNo()
                + "，门店 " + Optional.ofNullable(req.getStoreId()).orElse(0L)
                + "，已使用次数 " + used + "→" + usedAfter
                + "，操作人 " + operatorName + "(" + operatorId + ")"
                + Optional.ofNullable(req.getSummary()).filter(StringUtils::hasText)
                .map(e -> "，摘要：" + e).orElse("")
                + Optional.ofNullable(req.getRemark()).filter(StringUtils::hasText)
                .map(e -> "，备注：" + e).orElse("");
        MemberLogService.MemberLogDTO log = memberLogService.record(MemberLogService.RecordReq.builder()
                .refType(MemberLog.RefType.BENEFIT)
                .refId(benefit.getId())
                .refNo(benefit.getCode())
                .memberId(benefit.getMemberId())
                .action(MemberLog.Action.USE)
                .fromStatus(benefit.getStatus() == null ? null : benefit.getStatus().name())
                .toStatus(result.getBenefit().getStatus() == null ? null : result.getBenefit().getStatus().name())
                .content(content.length() > 512 ? content.substring(0, 512) : content)
                .logTime(now)
                .eventId(useEventId)
                .operator(operator)
                .build());
        // record 对已存在的 eventId 返回 null；并发下唯一键冲突也会抛异常回滚，两者都不会重复扣次数
        Zssert.checkNonNull(log, ResultCode.INVALID_PARAMS, "核销业务单号重复提交，请刷新后重试");
        return result;
    }

    @Override
    public IPage<MemberBenefitDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberBenefit> wrapper = req.toQueryWrapper();
        IPage<MemberBenefit> page = page(PageConverter.toMybatis(req, MemberBenefit.class), wrapper);

        IPage<MemberBenefitDTO> res = page.convert(beanConverter::fromMemberBenefit);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<MemberBenefitDTO> list(ListReq req) {
        QueryWrapper<MemberBenefit> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<MemberBenefitDTO> list = list(wrapper).stream()
                .map(beanConverter::fromMemberBenefit)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberBenefit.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + 分组，禁止在循环里查库。
     * needRule / needLogs 相互独立：只开启一项时只查对应的那一张表。
     */
    private void assemble(List<MemberBenefitDTO> records, ListReq req) {
        boolean needRule = BooleanUtils.isTrue(req.getNeedRule());
        boolean needLogs = BooleanUtils.isTrue(req.getNeedLogs());
        if (CollectionUtils.isEmpty(records) || (!needRule && !needLogs)) {
            return;
        }
        if (needRule) {
            assembleRules(records);
        }
        if (needLogs) {
            assembleLogs(records);
        }
    }

    private void assembleRules(List<MemberBenefitDTO> records) {
        Set<Long> ruleIds = records.stream()
                .map(MemberBenefit::getRuleId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ruleIds.isEmpty()) {
            return;
        }
        Map<Long, MemberBenefitRule> rules = memberBenefitRuleMapper.selectList(
                        Wrappers.<MemberBenefitRule>lambdaQuery()
                                .in(MemberBenefitRule::getId, ruleIds)
                                .last("limit 10000")).stream()
                .collect(Collectors.toMap(MemberBenefitRule::getId, e -> e, (a, b) -> a));
        records.forEach(e -> e.setRule(rules.get(e.getRuleId())));
    }

    /**
     * 变更日志走 MemberLogService 的只读 list（不直接依赖 member/core 的 Mapper）：
     * 按 refType=BENEFIT + 当前权益 id 集合一次 IN 查完，再按 refId 分组挂回 DTO。
     * 按日志 id 升序形成变更时间线；超出 LOG_BATCH_LIMIT 时截断，单条权益详情请走 /member/log/page。
     */
    private void assembleLogs(List<MemberBenefitDTO> records) {
        Set<Long> benefitIds = records.stream()
                .map(MemberBenefit::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (benefitIds.isEmpty()) {
            return;
        }
        List<MemberLogService.MemberLogDTO> logs = memberLogService.list(MemberLogService.ListReq.builder()
                .refType(MemberLog.RefType.BENEFIT)
                .refIds(benefitIds)
                .limitSize(LOG_BATCH_LIMIT)
                .orderByAsc(List.<SFunction<MemberLog, Long>>of(MemberLog::getId))
                .build());
        Map<Long, List<MemberLogService.MemberLogDTO>> logsByRefId = logs.stream()
                .filter(e -> e.getRefId() != null)
                .collect(Collectors.groupingBy(MemberLog::getRefId));
        records.forEach(e -> e.setLogs(logsByRefId.getOrDefault(e.getId(), List.of())));
    }

    /**
     * 生成全局唯一的权益实例编码（冲突重试，极端兜底拼接纳秒）。
     */
    private String generateUniqueCode() {
        for (int i = 0; i < 10; i++) {
            String code = "MB" + UUIDBuilder.generateCode(10);
            if (lambdaQuery().eq(MemberBenefit::getCode, code).count() == 0) {
                return code;
            }
        }
        return "MB" + UUIDBuilder.generateCode(10) + (System.nanoTime() % 1000);
    }
}
