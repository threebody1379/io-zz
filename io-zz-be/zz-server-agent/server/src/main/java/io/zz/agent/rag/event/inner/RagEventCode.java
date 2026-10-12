package io.zz.agent.rag.event.inner;

import io.zz.support.event.IEventCode;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 事件码。事件名小写中划线，常量名大写下划线 + 语义后缀（_UPSERTED / _DELETED / _STATUS_CHANGED）。
 * 跨服务事件放到 event/outer/ 下。
 */
@Getter
@AllArgsConstructor
public enum RagEventCode implements IEventCode {
    KNOWLEDGE_UPSERTED("knowledge-upserted", "知识库变更"),
    KNOWLEDGE_COLLECTION_UPSERTED("knowledge-collection-upserted", "知识库Collection变更"),
    KNOWLEDGE_DATA_SOURCE_UPSERTED("knowledge-data-source-upserted", "向量数据源变更"),
    KNOWLEDGE_DOCUMENT_UPSERTED("knowledge-document-upserted", "知识库文档变更"),
    ;

    private final String eventName;
    private final String desc;
}
