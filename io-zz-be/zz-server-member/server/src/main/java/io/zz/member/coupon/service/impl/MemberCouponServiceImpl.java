package io.zz.member.coupon.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.member.coupon.dao.CouponTemplateMapper;
import io.zz.member.coupon.dao.MemberCouponMapper;
import io.zz.member.coupon.entity.CouponTemplate;
import io.zz.member.coupon.entity.MemberCoupon;
import io.zz.member.coupon.event.inner.CouponEventCode;
import io.zz.member.coupon.event.inner.payload.MemberCouponUpsertedPayload;
import io.zz.member.coupon.processor.ShipProcessor;
import io.zz.member.coupon.processor.UseProcessor;
import io.zz.member.coupon.service.BeanConverter;
import io.zz.member.coupon.service.MemberCouponService;
import io.zz.member.core.entity.MemberLog;
import io.zz.member.core.service.MemberLogService;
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
 * 会员优惠券：券实例的增改查统计、按模板发放与核销。
 * 发放时固化模板快照，模板后续变更不会追溯影响已发放券。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberCouponServiceImpl extends ServiceImpl<MemberCouponMapper, MemberCoupon>
        implements MemberCouponService {

    /** 批量装配变更日志的上限：一次 IN 查完当前页全部券，避免无界查询 */
    private static final int LOG_BATCH_LIMIT = 10000;

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final CouponTemplateMapper couponTemplateMapper;
    private final MemberLogService memberLogService;
    /** 延迟查找处理器：处理器会回调本 Service 的 upsert，构造器直接注入会形成循环依赖 */
    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        MemberCoupon coupon = req.getCoupon();
        Zssert.checkNonNull(coupon, "会员优惠券不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        MemberCouponDTO exist = Optional.ofNullable(coupon.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (coupon.getId() == null) {
            Zssert.checkNonNull(coupon.getMemberId(), "会员ID不能为空");
            Zssert.checkNonNull(coupon.getTemplateId(), "优惠券模板ID不能为空");
            CouponTemplate template = couponTemplateMapper.selectById(coupon.getTemplateId());
            Zssert.checkNonNull(template, ResultCode.ENTITY_NOT_FOUND, "优惠券模板不存在");
            Zssert.check(template.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "优惠券模板已禁用，不能发放");

            // 模板快照 + 缺省值：均由后端填充，不接收前端传入
            coupon.setCode(generateUniqueCode());
            coupon.setName(template.getName());
            coupon.setType(template.getType());
            coupon.setConfig(template.getConfig());
            coupon.setSource(Optional.ofNullable(coupon.getSource()).orElse(MemberCoupon.Source.MANUAL));
            coupon.setStatus(Optional.ofNullable(coupon.getStatus()).orElse(MemberCoupon.Status.AVAILABLE));
            coupon.setGrantTime(Optional.ofNullable(coupon.getGrantTime()).orElse(LocalDateTime.now()));
            coupon.setEffectiveTime(Optional.ofNullable(coupon.getEffectiveTime()).orElse(coupon.getGrantTime()));
            if (coupon.getExpireTime() == null && template.getValidDays() != null && template.getValidDays() > 0) {
                coupon.setExpireTime(coupon.getEffectiveTime().plusDays(template.getValidDays()));
            }
            Zssert.isTrue(coupon.getExpireTime() == null
                            || !coupon.getExpireTime().isBefore(coupon.getEffectiveTime()),
                    "失效时间不能早于生效时间");

            coupon.setCreator(req.getOperator().getOperatorName());
            coupon.setCreatorId(req.getOperator().getOperatorId());
            coupon.setModifier(req.getOperator().getOperatorName());
            coupon.setModifierId(req.getOperator().getOperatorId());
            if (template.getOrgId() != null) {
                coupon.setOrgId(template.getOrgId());
                coupon.setOrgName(template.getOrgName());
            } else if (coupon.getOrgId() == null) {
                coupon.setOrgId(req.getOperator().getOperatorOrgId());
                coupon.setOrgName(req.getOperator().getOperatorOrgName());
            }
            isChanged = true;
            save(coupon);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "会员优惠券不存在");
            // 会员 / 模板 / 编码 / 快照均为发放时固化，不允许修改
            Zssert.check(coupon.getMemberId() == null, ResultCode.INVALID_PARAMS, "所属会员不能修改");
            Zssert.check(coupon.getTemplateId() == null, ResultCode.INVALID_PARAMS, "优惠券模板不能修改");
            Zssert.check(coupon.getCode() == null, ResultCode.INVALID_PARAMS, "券码不能修改");
            Zssert.check(coupon.getName() == null, ResultCode.INVALID_PARAMS, "券名称快照不能修改");
            Zssert.check(coupon.getType() == null, ResultCode.INVALID_PARAMS, "券类型快照不能修改");
            Zssert.check(coupon.getConfig() == null, ResultCode.INVALID_PARAMS, "券配置快照不能修改");
            Zssert.check(coupon.getSource() == null, ResultCode.INVALID_PARAMS, "发放来源不能修改");
            Zssert.check(coupon.getSourceNo() == null, ResultCode.INVALID_PARAMS, "来源单号不能修改");
            Zssert.check(coupon.getGrantTime() == null, ResultCode.INVALID_PARAMS, "发放时间不能修改");
            Zssert.check(coupon.getEffectiveTime() == null, ResultCode.INVALID_PARAMS, "生效时间不能修改");
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(coupon, "id");
            coupon.setModifier(req.getOperator().getOperatorName());
            coupon.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(coupon);
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<MemberCoupon> nullUpdater = Wrappers.<MemberCoupon>update()
                        .eq("id", coupon.getId());
                req.getUpdateNullFields().forEach(field ->
                        nullUpdater.set(EntityColumnUtils.columnOf(MemberCoupon.class, field), null));
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        MemberCouponDTO upserted = list(ListReq.builder().id(coupon.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            // 领域通用日志由 MemberCouponHandler 消费本事件后写入（按字段 diff 生成摘要）
            eventProducer.send(CouponEventCode.MEMBER_COUPON_UPSERTED,
                    MemberCouponUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .operator(req.getOperator())
                            .scene(req.getScene())
                            .eventId(UUIDBuilder.generateLongUuid())
                            .build());
        }
        return UpsertDTO.builder()
                .coupon(upserted)
                .build();
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public ShipProcessor.ShipResult ship(ShipReq req) {
        Zssert.checkNonNull(req, "发放请求不能为空");
        Zssert.checkNonNull(req.getMemberId(), "会员ID不能为空");
        Zssert.checkNonNull(req.getTemplateId(), "优惠券模板ID不能为空");
        MemberCoupon.Source source = Optional.ofNullable(req.getSource()).orElse(MemberCoupon.Source.MANUAL);
        WebOperator operator = Optional.ofNullable(req.getOperator()).orElse(WebOperator.SYS);

        // 发放依据必须是启用的模板（与 upsert 新增分支保持一致）
        CouponTemplate template = couponTemplateMapper.selectById(req.getTemplateId());
        Zssert.checkNonNull(template, ResultCode.ENTITY_NOT_FOUND, "优惠券模板不存在");
        Zssert.check(template.getStatus() == EnableEnum.ENABLE,
                ResultCode.INVALID_PARAMS, "优惠券模板已禁用，不能发放");
        Zssert.checkNonNull(template.getType(), ResultCode.INVALID_PARAMS, "优惠券类型不能为空");

        // 幂等：同一会员 + 模板 + 来源单号视为同一次发放，直接返回已有券
        if (StringUtils.hasText(req.getSourceNo())) {
            MemberCouponDTO exist = list(ListReq.builder()
                            .memberId(req.getMemberId())
                            .templateId(req.getTemplateId())
                            .sourceNo(req.getSourceNo())
                            .limitSize(1)
                            .build())
                    .stream().findFirst().orElse(null);
            if (exist != null) {
                return ShipProcessor.ShipResult.success(exist);
            }
        }

        // 发行量与限领校验在发放前完成；并发下的最终一致由 issued_count 条件更新兜底
        int total = Optional.ofNullable(template.getTotalCount()).orElse(0);
        int issued = Optional.ofNullable(template.getIssuedCount()).orElse(0);
        Zssert.check(total <= 0 || issued < total, ResultCode.INVALID_PARAMS, "优惠券已发放完");
        int perMemberLimit = Optional.ofNullable(template.getPerMemberLimit()).orElse(0);
        if (perMemberLimit > 0) {
            long claimed = lambdaQuery()
                    .eq(MemberCoupon::getMemberId, req.getMemberId())
                    .eq(MemberCoupon::getTemplateId, req.getTemplateId())
                    .count();
            Zssert.check(claimed < perMemberLimit, ResultCode.INVALID_PARAMS, "已达该优惠券每人限领数量");
        }

        // 运行时查找处理器：默认实现兜底，后续特定类型的实现按 order 优先
        ShipProcessor processor = applicationContext.getBeansOfType(ShipProcessor.class).values().stream()
                .filter(e -> e.supports(template.getType()))
                .min(Comparator.comparingInt(ShipProcessor::order))
                .orElse(null);
        Zssert.checkNonNull(processor, ResultCode.INVALID_PARAMS,
                "券类型[" + template.getType().getDesc() + "]暂无发放处理器");

        ShipProcessor.ShipContext context = ShipProcessor.ShipContext.builder()
                .memberId(req.getMemberId())
                .template(template)
                .source(source)
                .sourceNo(req.getSourceNo())
                .grantTime(req.getGrantTime())
                .summary(req.getSummary())
                .remark(req.getRemark())
                .operator(operator)
                .build();
        context.check();
        ShipProcessor.ShipResult result = processor.ship(context);
        Zssert.check(result != null && Boolean.TRUE.equals(result.getSuccess()) && result.getCoupon() != null,
                ResultCode.INVALID_PARAMS, "优惠券发放失败：{}",
                result == null ? "无发放结果" : result.getMsg());

        // 条件累加已发放数量：CAS 失败说明被并发发放抢先，抛异常回滚本事务内刚生成的券
        UpdateWrapper<CouponTemplate> counterUpdater = Wrappers.<CouponTemplate>update()
                .eq("id", template.getId())
                .setSql("issued_count = issued_count + 1");
        if (total > 0) {
            counterUpdater.eq("issued_count", issued);
        }
        Zssert.check(couponTemplateMapper.update(null, counterUpdater) > 0,
                ResultCode.INVALID_PARAMS, "优惠券已发放完，请重试");
        return result;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UseProcessor.UseResult use(UseReq req) {
        Zssert.checkNonNull(req, "核销请求不能为空");
        Zssert.checkStringNotEmpty(req.getBizNo(), ResultCode.INVALID_PARAMS, "核销业务单号不能为空");
        Zssert.checkStringNotEmpty(req.getOrderNo(), ResultCode.INVALID_PARAMS, "核销订单号不能为空");
        Zssert.check(req.getCouponId() != null || StringUtils.hasText(req.getCode()),
                ResultCode.INVALID_PARAMS, "券ID或核销码不能为空");
        WebOperator operator = Optional.ofNullable(req.getOperator()).orElse(WebOperator.SYS);
        String operatorName = Optional.ofNullable(operator.getOperatorName()).orElse("系统");
        Long operatorId = Optional.ofNullable(operator.getOperatorId()).orElse(0L);

        // 幂等：核销业务单号落成 member_log.event_id（USE:<bizNo> 前缀，与 MQ eventId 区分）
        String useEventId = "USE:" + req.getBizNo();
        MemberLog usedLog = memberLogService.list(MemberLogService.ListReq.builder()
                        .eventId(useEventId)
                        .limitSize(1)
                        .build())
                .stream().findFirst().orElse(null);
        if (usedLog != null) {
            MemberCouponDTO coupon = list(ListReq.builder().id(usedLog.getRefId()).limitSize(1).build())
                    .stream().findFirst().orElse(null);
            return UseProcessor.UseResult.success(coupon, "核销业务单号已处理，幂等返回");
        }

        // 行锁加载券：并发核销串行执行，防止重复使用
        MemberCoupon coupon = lambdaQuery()
                .eq(req.getCouponId() != null, MemberCoupon::getId, req.getCouponId())
                .eq(req.getCouponId() == null, MemberCoupon::getCode, req.getCode())
                .last("limit 1 for update")
                .list()
                .stream().findFirst().orElse(null);
        Zssert.checkNonNull(coupon, ResultCode.ENTITY_NOT_FOUND, "会员优惠券不存在");

        LocalDateTime now = LocalDateTime.now();
        Zssert.check(coupon.getStatus() == MemberCoupon.Status.AVAILABLE,
                ResultCode.INVALID_PARAMS, "优惠券状态不可用，不能核销");
        Zssert.check(coupon.getEffectiveTime() == null || !now.isBefore(coupon.getEffectiveTime()),
                ResultCode.INVALID_PARAMS, "优惠券尚未生效");
        Zssert.check(coupon.getExpireTime() == null || !now.isAfter(coupon.getExpireTime()),
                ResultCode.INVALID_PARAMS, "优惠券已过期");

        // 运行时查找处理器：默认实现兜底，后续特定类型的实现按 order 优先
        UseProcessor processor = applicationContext.getBeansOfType(UseProcessor.class).values().stream()
                .filter(e -> e.supports(coupon))
                .min(Comparator.comparingInt(UseProcessor::order))
                .orElse(null);
        Zssert.checkNonNull(processor, ResultCode.INVALID_PARAMS,
                "券类型[" + coupon.getType() + "]暂无核销处理器");

        UseProcessor.UseContext context = UseProcessor.UseContext.builder()
                .coupon(coupon)
                .orderNo(req.getOrderNo())
                .summary(req.getSummary())
                .remark(req.getRemark())
                .operator(operator)
                .build();
        context.check();
        UseProcessor.UseResult result = processor.use(context);
        Zssert.check(result != null && Boolean.TRUE.equals(result.getSuccess()) && result.getCoupon() != null,
                ResultCode.INVALID_PARAMS, "优惠券核销失败：{}",
                result == null ? "无核销结果" : result.getMsg());

        // 核销留痕与幂等同事务：复用 member_log.event_id 唯一键（USE:<bizNo>）
        String content = "核销券码 " + coupon.getCode()
                + "，业务单号 " + req.getBizNo()
                + "，订单号 " + req.getOrderNo()
                + "，操作人 " + operatorName + "(" + operatorId + ")"
                + Optional.ofNullable(req.getSummary()).filter(StringUtils::hasText)
                .map(e -> "，摘要：" + e).orElse("")
                + Optional.ofNullable(req.getRemark()).filter(StringUtils::hasText)
                .map(e -> "，备注：" + e).orElse("");
        MemberLogService.MemberLogDTO log = memberLogService.record(MemberLogService.RecordReq.builder()
                .refType(MemberLog.RefType.COUPON)
                .refId(coupon.getId())
                .refNo(coupon.getCode())
                .memberId(coupon.getMemberId())
                .action(MemberLog.Action.USE)
                .fromStatus(coupon.getStatus() == null ? null : coupon.getStatus().name())
                .toStatus(result.getCoupon().getStatus() == null ? null : result.getCoupon().getStatus().name())
                .content(content.length() > 512 ? content.substring(0, 512) : content)
                .logTime(now)
                .eventId(useEventId)
                .operator(operator)
                .build());
        Zssert.checkNonNull(log, ResultCode.INVALID_PARAMS, "核销业务单号重复提交，请刷新后重试");
        return result;
    }

    @Override
    public IPage<MemberCouponDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<MemberCoupon> wrapper = req.toQueryWrapper();
        IPage<MemberCoupon> page = page(PageConverter.toMybatis(req, MemberCoupon.class), wrapper);

        IPage<MemberCouponDTO> res = page.convert(beanConverter::fromMemberCoupon);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<MemberCouponDTO> list(ListReq req) {
        QueryWrapper<MemberCoupon> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<MemberCouponDTO> list = list(wrapper).stream()
                .map(beanConverter::fromMemberCoupon)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(MemberCoupon.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 关联数据一律批量查 + 分组，禁止在循环里查库。
     * needTemplate / needLogs 相互独立：只开启一项时只查对应的那一张表。
     */
    private void assemble(List<MemberCouponDTO> records, ListReq req) {
        boolean needTemplate = BooleanUtils.isTrue(req.getNeedTemplate());
        boolean needLogs = BooleanUtils.isTrue(req.getNeedLogs());
        if (CollectionUtils.isEmpty(records) || (!needTemplate && !needLogs)) {
            return;
        }
        if (needTemplate) {
            assembleTemplates(records);
        }
        if (needLogs) {
            assembleLogs(records);
        }
    }

    private void assembleTemplates(List<MemberCouponDTO> records) {
        Set<Long> templateIds = records.stream()
                .map(MemberCoupon::getTemplateId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (templateIds.isEmpty()) {
            return;
        }
        Map<Long, CouponTemplate> templates = couponTemplateMapper.selectList(
                        Wrappers.<CouponTemplate>lambdaQuery()
                                .in(CouponTemplate::getId, templateIds)
                                .last("limit 10000")).stream()
                .collect(Collectors.toMap(CouponTemplate::getId, e -> e, (a, b) -> a));
        records.forEach(e -> e.setTemplate(templates.get(e.getTemplateId())));
    }

    /**
     * 变更日志走 MemberLogService 的只读 list：按 refType=COUPON + 当前券 id 集合一次 IN 查完，
     * 再按 refId 分组挂回 DTO，按日志 id 升序形成时间线。
     */
    private void assembleLogs(List<MemberCouponDTO> records) {
        Set<Long> couponIds = records.stream()
                .map(MemberCoupon::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (couponIds.isEmpty()) {
            return;
        }
        List<MemberLogService.MemberLogDTO> logs = memberLogService.list(MemberLogService.ListReq.builder()
                .refType(MemberLog.RefType.COUPON)
                .refIds(couponIds)
                .limitSize(LOG_BATCH_LIMIT)
                .orderByAsc(List.<SFunction<MemberLog, Long>>of(MemberLog::getId))
                .build());
        Map<Long, List<MemberLogService.MemberLogDTO>> logsByRefId = logs.stream()
                .filter(e -> e.getRefId() != null)
                .collect(Collectors.groupingBy(MemberLog::getRefId));
        records.forEach(e -> e.setLogs(logsByRefId.getOrDefault(e.getId(), List.of())));
    }

    /**
     * 生成全局唯一的券码（冲突重试，极端兜底拼接纳秒）。
     */
    private String generateUniqueCode() {
        for (int i = 0; i < 10; i++) {
            String code = "MC" + UUIDBuilder.generateCode(10);
            if (lambdaQuery().eq(MemberCoupon::getCode, code).count() == 0) {
                return code;
            }
        }
        return "MC" + UUIDBuilder.generateCode(10) + (System.nanoTime() % 1000);
    }
}
