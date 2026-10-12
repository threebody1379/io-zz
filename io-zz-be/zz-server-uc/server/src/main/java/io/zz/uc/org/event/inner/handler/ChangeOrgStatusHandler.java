package io.zz.uc.org.event.inner.handler;

import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.uc.org.entity.Org;
import io.zz.uc.org.event.inner.OrgEventCode;
import io.zz.uc.org.event.inner.payload.OrgUpsertedPayload;
import io.zz.uc.org.service.OrgService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 组织启用/禁用事件级联处理器：
 * - 组织被禁用(DISABLE)时，将其所有仍启用的直接子级禁用，子级禁用事件继续向下传播，直至整个子树禁用；
 * - 组织被启用(ENABLE)时，若其上级仍处于禁用状态则一并启用，上级启用事件继续向上传播，直至已启用祖先。
 * 保证不出现「上级禁用、子级启用」的状态。状态无变化的事件不会触发任何操作，天然幂等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChangeOrgStatusHandler {
    private final EventConsumer eventConsumer;
    private final OrgService orgService;

    public void onOrgEvent(Event event, EventConsumer.Context context) {
        OrgUpsertedPayload payload = event.normalize(OrgUpsertedPayload.class);
        OrgService.OrgDTO newValue = payload.getNewValue();
        if (newValue == null) {
            return;
        }
        if (payload.isStatusTransitedTo(EnableEnum.DISABLE)) {
            orgService.list(OrgService.ListReq.builder()
                            .parentId(newValue.getId())
                            .status(EnableEnum.ENABLE)
                            .limitSize(10_000)
                            .build())
                    .forEach(child -> orgService.upsert(OrgService.UpsertReq.builder()
                            .org(Org.builder()
                                    .id(child.getId())
                                    .status(EnableEnum.DISABLE)
                                    .build())
                            .scene("组织状态更新:禁用")
                            .operator(payload.getOperator())
                            .build()));
        }
        if (payload.isStatusTransitedTo(EnableEnum.ENABLE)) {
            if (newValue.getParentId() != null) {
                orgService.list(OrgService.ListReq.builder()
                                .status(EnableEnum.DISABLE)
                                .id(newValue.getParentId()).build()).stream().findFirst()
                        .ifPresent(parent -> orgService.upsert(OrgService.UpsertReq.builder()
                                .org(Org.builder()
                                        .id(parent.getId())
                                        .status(EnableEnum.ENABLE)
                                        .build())
                                .scene("组织状态更新:启用")
                                .operator(payload.getOperator())
                                .build()));
            }
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(OrgEventCode.ORG_UPSERTED, this::onOrgEvent, "onOrgEvent@ChangeOrgStatusHandler");
    }
}
