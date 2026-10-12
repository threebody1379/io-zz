package io.zz.agent.rag.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.agent.rag.datasource.DataSourceProvider;
import io.zz.agent.rag.datasource.impl.QdrantDatasourceImpl;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * 向量数据源：Collection 实际落地的向量库实例（Qdrant 等）。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "knowledge_data_source", autoResultMap = true)
public class KnowledgeDataSource extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 数据源编码，租户内唯一
     */
    private String code;

    /**
     * 数据源名称
     */
    private String name;

    /**
     * 向量库类型
     */
    private Type type;

    /**
     * 服务地址，如 http://127.0.0.1:6334（gRPC 端口；REST 端口 6333 仅用于 HTTP API，本连接器走 gRPC 必须连 6334）
     */
    private String url;

    /**
     * 用户名，可为空
     */
    private String username;

    /**
     * 访问密码或 apiKey（加密存储：写库自动加密、查询自动解密，仅支持 = / IN 等值检索）
     */
    @EncryptField(maskType = MaskType.GENERAL)
    private String password;

    /**
     * 状态：ENABLE / DISABLE
     */
    private EnableEnum status;

    /**
     * 向量库类型。
     */
    @Getter
    @AllArgsConstructor
    public enum Type {
        QDRANT("Qdrant", QdrantDatasourceImpl.class),
        ;

        private final String desc;
        private final Class<? extends DataSourceProvider> clazz;
    }
}
