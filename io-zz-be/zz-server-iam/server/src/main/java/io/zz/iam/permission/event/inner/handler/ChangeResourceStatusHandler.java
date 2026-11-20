package io.zz.iam.permission.event.inner.handler;

import io.zz.support.common.enums.EnableEnum;
import io.zz.support.event.Event;
import io.zz.support.event.consumer.EventConsumer;
import io.zz.iam.permission.entity.Resource;
import io.zz.iam.permission.event.inner.PermissionEventCode;
import io.zz.iam.permission.event.inner.payload.ResourceUpsertedPayload;
import io.zz.iam.permission.service.ResourceService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 资源启用/禁用事件级联处理器：
 * - 资源被禁用(DISABLE)时，将其所有仍启用的直接子资源禁用，子资源禁用事件继续向下传播，直至整个子树禁用；
 * - 资源被启用(ENABLE)时，若其上级仍处于禁用状态则一并启用，上级启用事件继续向上传播，直至已启用祖先。
 * 保证不出现「上级禁用、子级启用」的状态。状态无变化的事件不会触发任何操作，天然幂等。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChangeResourceStatusHandler {
    private final EventConsumer eventConsumer;
    private final ResourceService resourceService;

    public void onResourceEvent(Event event, EventConsumer.Context context) {
        ResourceUpsertedPayload payload = event.normalize(ResourceUpsertedPayload.class);
        ResourceService.ResourceDTO newValue = payload.getNewValue();
        if (newValue == null) {
            return;
        }
        if (payload.isStatusTransitedTo(EnableEnum.DISABLE)) {
            resourceService.list(ResourceService.ListReq.builder()
                            .parentId(newValue.getId())
                            .status(EnableEnum.ENABLE)
                            .limitSize(10_000)
                            .build())
                    .forEach(child -> resourceService.upsert(ResourceService.UpsertReq.builder()
                            .resource(Resource.builder()
                                    .id(child.getId())
                                    .status(EnableEnum.DISABLE)
                                    .build())
                            .scene("资源状态更新:禁用")
                            .operator(payload.getOperator())
                            .build()));
        }
        if (payload.isStatusTransitedTo(EnableEnum.ENABLE)) {
            if (newValue.getParentId() != null) {
                resourceService.list(ResourceService.ListReq.builder()
                                .status(EnableEnum.DISABLE)
                                .id(newValue.getParentId()).build()).stream().findFirst()
                        .ifPresent(parent -> resourceService.upsert(ResourceService.UpsertReq.builder()
                                .resource(Resource.builder()
                                        .id(parent.getId())
                                        .status(EnableEnum.ENABLE)
                                        .build())
                                .scene("资源状态更新:启用")
                                .operator(payload.getOperator())
                                .build()));
            }
        }
    }

    @PostConstruct
    public void register() {
        eventConsumer.registerHandler(PermissionEventCode.RESOURCE_UPSERTED, this::onResourceEvent, "onResourceEvent@ChangeResourceStatusHandler");
    }
}
