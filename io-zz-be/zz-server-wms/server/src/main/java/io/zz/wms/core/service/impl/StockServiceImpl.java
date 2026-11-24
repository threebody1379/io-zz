package io.zz.wms.core.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.wms.core.dao.LpnMapper;
import io.zz.wms.core.domain.Lpn;
import io.zz.wms.core.processor.StockProcessor;
import io.zz.wms.core.service.StockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 库存服务：按 Action 分发处理器；数量写库收敛到 {@link #applyQty}（LPN version CAS）。
 * <p>
 * 范式与 TicketService#process / InventoryService#applyQty 一致：业务编排在 processor，
 * 这里只做入口校验、LPN 预加载、统一事务与原子数量变更。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockServiceImpl extends ServiceImpl<LpnMapper, Lpn> implements StockService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final ApplicationContext applicationContext;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public StockProcessor.ProcessResult process(ProcessReq req) {
        Zssert.checkNonNull(req, "处理请求不能为空");
        StockProcessor.Action action = Optional.ofNullable(req.getAction())
                .orElseThrow(() -> ResultCode.INVALID_PARAMS.toException("处理动作不能为空"));
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        Lpn lpn = action.isLoadLpn() ? requireLpn(req.getLpnId()) : null;
        StockProcessor processor = applicationContext.getBean(action.getProcessor());
        StockProcessor.ProcessResult result = processor.process(StockProcessor.ProcessContext.builder()
                .action(action)
                .lpn(lpn)
                .params(Optional.ofNullable(req.getParams()).orElse(Map.of()))
                .operator(req.getOperator())
                .build());
        // 处理器用异常表达失败；success=false 统一转业务异常
        Zssert.check(Boolean.TRUE.equals(result.getSuccess()), ResultCode.INVALID_PARAMS, result.getMsg());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public QtyDTO applyQty(ApplyQtyParam param) {
        Zssert.checkNonNull(param, "数量变更参数不能为空");
        Zssert.checkNonNull(param.getLpnId(), ResultCode.INVALID_PARAMS, "LPN id 不能为空");
        Zssert.checkNonNull(param.getOperator(), "操作人不能为空");
        Lpn before = baseMapper.selectById(param.getLpnId());
        Zssert.checkNonNull(before, ResultCode.ENTITY_NOT_FOUND, "LPN 不存在");
        int expected = versionOf(before, param.getVersion());

        BigDecimal available = nvl(before.getAvailableQty()).add(nvl(param.getAvailableDelta()));
        BigDecimal locked = nvl(before.getLockedQty()).add(nvl(param.getLockedDelta()));
        BigDecimal frozen = nvl(before.getFrozenQty()).add(nvl(param.getFrozenDelta()));
        BigDecimal total = nvl(before.getTotalQty()).add(nvl(param.getTotalDelta()));
        Zssert.check(available.compareTo(ZERO) >= 0 && locked.compareTo(ZERO) >= 0
                        && frozen.compareTo(ZERO) >= 0 && total.compareTo(ZERO) >= 0,
                ResultCode.INVALID_PARAMS, "变更后数量不能为负");

        boolean updated = update(Wrappers.<Lpn>lambdaUpdate()
                .eq(Lpn::getId, before.getId())
                .eq(Lpn::getVersion, expected)
                .set(Lpn::getAvailableQty, available)
                .set(Lpn::getLockedQty, locked)
                .set(Lpn::getFrozenQty, frozen)
                .set(Lpn::getTotalQty, total)
                .set(Lpn::getLocationId, param.getLocationId())
                .set(Lpn::getLocationCode, param.getLocationCode())
                .set(Lpn::getVersion, expected + 1)
                .set(Lpn::getModifier, param.getOperator().getOperatorName())
                .set(Lpn::getModifierId, param.getOperator().getOperatorId()));
        Zssert.check(updated, ResultCode.INVALID_PARAMS, "LPN 已被他人修改，请刷新后重试");

        return QtyDTO.builder()
                .before(before)
                .after(baseMapper.selectById(before.getId()))
                .build();
    }

    private Lpn requireLpn(Long id) {
        Zssert.checkNonNull(id, ResultCode.INVALID_PARAMS, "LPN id 不能为空");
        Lpn lpn = baseMapper.selectById(id);
        Zssert.checkNonNull(lpn, ResultCode.ENTITY_NOT_FOUND, "LPN 不存在");
        return lpn;
    }

    private int versionOf(Lpn lpn, Integer expected) {
        Integer current = lpn.getVersion();
        Zssert.checkNonNull(current, ResultCode.INVALID_PARAMS, "数据缺少版本号，请刷新后重试");
        if (expected != null) {
            Zssert.check(Objects.equals(current, expected), ResultCode.INVALID_PARAMS,
                    "版本冲突，请刷新后重试");
        }
        return current;
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? ZERO : value;
    }
}
