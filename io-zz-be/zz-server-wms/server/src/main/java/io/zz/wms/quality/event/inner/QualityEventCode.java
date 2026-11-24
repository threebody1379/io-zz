package io.zz.wms.quality.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** WMS 质检域事件码：任务创建 / 编辑 / 判定统一写 wms_log。 */
@Getter
@AllArgsConstructor
public enum QualityEventCode implements IEventCode {
    QUALITY_TASK_UPSERTED("wms-quality-task-upserted", "质检任务变更"),
    ;

    private final String eventName;
    private final String desc;
}
