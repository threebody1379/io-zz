package io.zz.wms.core.event.inner.payload;

import io.zz.support.common.web.WebOperator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** core 域事件体：newValue / oldValue 为事件发生时的大纲 DTO，operator 为实际操作人。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CoreUpsertedPayload implements Serializable {

    /** 实体类型：取 Log.RefType 名称或 STOCK_RECORD */
    private String refType;
    private Long refId;
    private Object newValue;
    private Object oldValue;
    private WebOperator operator;
}
