package io.zz.agent.rag.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.agent.rag.extraction.parser.model.ParseConfig;
import io.zz.agent.rag.extraction.parser.model.ParserType;
import io.zz.agent.rag.extraction.splitter.model.ChunkConfig;
import io.zz.agent.rag.extraction.splitter.model.ChunkStrategy;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.dao.entity.UpsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 知识库文档：一篇原始文档，归属 {@link Knowledge}，并写入某个 {@link KnowledgeCollection}。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "knowledge_document", autoResultMap = true)
public class KnowledgeDocument extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属知识库 knowledge.id
     */
    private Long knowledgeId;

    /**
     * 所属 Collection knowledge_collection.id
     */
    private Long knowledgeCollectionId;

    /**
     * 文档标题
     */
    private String title;

    /**
     * 原始文件地址
     */
    private String fileUrl;

    /**
     * 解析后的正文，切片前的原始文本
     */
    private String rawContent;

    /**
     * 解析器类型：TIKA（本地，默认）/ DOCLING（远端版面理解）
     */
    private ParserType parserType;

    /**
     * 分片策略
     */
    private ChunkStrategy chunkStrategy;

    /**
     * 解析参数（JSON）：Docling 远端地址 / apiKey / OCR / 超时等，
     * 解析时直接传入，无全局默认兜底；为空时解析失败。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private ParseConfig parseConfig;

    /**
     * 分片参数（JSON）：片长与重叠，
     * 分片时直接传入，无全局默认兜底；为空时分片失败。
     */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private ChunkConfig chunkConfig;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 处理状态：PENDING / PROCESSING / PROCESSED / FAILED
     */
    private ProcessingStatus processingStatus;

    /**
     * 文档处理状态：文档上传后进入 {@link #PENDING}（待处理），由 AddDocumentHandler 异步消费事件进行解析、
     * 切片与向量化写入 Collection，期间流转为 {@link #PROCESSING}，成功置 {@link #PROCESSED}，失败置 {@link #FAILED}。
     * <p>
     * 枚举名（如 {@code PENDING}）直接作为存储值落库（varchar）。
     */
    @Getter
    @AllArgsConstructor
    public enum ProcessingStatus {
        PENDING("待处理"),
        PROCESSING("处理中"),
        PROCESSED("已处理"),
        FAILED("处理失败");

        private final String desc;

        /**
         * 由枚举名（如 PENDING）解析；空白返回 null，未知名称返回 {@link #FAILED}（视为异常态）。
         */
        public static ProcessingStatus fromCode(String code) {
            if (code == null || code.isBlank()) {
                return null;
            }
            try {
                return ProcessingStatus.valueOf(code.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                return FAILED;
            }
        }
    }
}
