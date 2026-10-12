package io.zz.infra.region.event.inner.handler;

import io.zz.infra.region.domain.Region;
import io.zz.infra.region.event.inner.RegionEventCode;
import io.zz.infra.region.event.inner.payload.RegionUpsertedPayload;
import io.zz.infra.region.service.RegionService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 行政区划启用/禁用事件级联处理器（参考 org 的 ChangeOrgStatusHandler）：
 * - 区划被禁用(DISABLE)时，将其所有仍启用的直接子级禁用，子级禁用事件继续向下传播，直至整个子树禁用；
 * - 区划被启用(ENABLE)时，若其上级仍处于禁用状态则一并启用，上级启用事件继续向上传播，直至已启用祖先。
 * 保证不出现「上级禁用、子级启用」的状态。状态无变化的事件不会触发任何操作，天然幂等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChangeRegionStatusHandler {
    private final EventConsumer eventConsumer;
    private final RegionService regionService;

    public void onRegionEvent(Event event, EventConsumer.Context context) {
        RegionUpsertedPayload payload = event.normalize(RegionUpsertedPayload.class);
        RegionService.RegionDTO newValue = payload.getNewValue();
        if (newValue == null) {
            return;
        }
        if (payload.isStatusTransitedTo(EnableEnum.DISABLE)) {
            regionService.list(RegionService.ListReq.builder()
                            .parentId(newValue.getId())
                            .status(EnableEnum.ENABLE)
                            .limitSize(10_000)
                            .build())
                    .forEach(child -> regionService.upsert(RegionService.UpsertReq.builder()
                            .region(Region.builder()
                                    .id(child.getId())
                                    .status(EnableEnum.DISABLE)
                                    .build())
                            .scene("行政区划状态更新:禁用")
                            .operator(payload.getOperator())
                            .build()));
        }
        if (payload.isStatusTransitedTo(EnableEnum.ENABLE)) {
            if (newValue.getParentId() != null) {
                regionService.list(RegionService.ListReq.builder()
                                .status(EnableEnum.DISABLE)
                                .id(newValue.getParentId())
                                .build()).stream().findFirst()
                        .ifPresent(parent -> regionService.upsert(RegionService.UpsertReq.builder()
                                .region(Region.builder()
                                        .id(parent.getId())
                                        .status(EnableEnum.ENABLE)
                                        .build())
                                .scene("行政区划状态更新:启用")
                                .operator(payload.getOperator())
                                .build()));
            }
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(RegionEventCode.REGION_UPSERTED, this::onRegionEvent, "onRegionEvent@ChangeRegionStatusHandler");
    }
}
