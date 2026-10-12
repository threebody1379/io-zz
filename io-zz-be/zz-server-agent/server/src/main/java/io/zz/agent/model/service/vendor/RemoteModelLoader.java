package io.zz.agent.model.service.vendor;

import io.zz.agent.model.service.ModelCredentialService.RemoteModel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 厂商模型列表加载器：按协议实现「怎么调、怎么解析」。
 * <p>
 * 与 {@link ChatModelBuilder} / {@link EmbeddingModelBuilder} 同一套路：每个协议一种实现，
 * 实现类在 {@code ModelVendor.ProtocolType} 上登记，由调用方按协议从容器取实例调用；
 * 必须注册成 Spring Bean（{@code @Component}）。
 */
public interface RemoteModelLoader {

    /**
     * 拉取厂商开放的模型列表。
     *
     * @param meta 厂商 + 凭证快照
     * @return 模型列表（code / name）
     */
    List<RemoteModel> load(RemoteModelMeta meta);

    /**
     * 拉取厂商模型列表所需的「厂商 + 凭证」快照（不含具体模型）。
     * <p>
     * 由调用方（{@code ModelCredentialServiceImpl}）组装：{@code modelsPath} 已按
     * 「厂商配置优先，未配置取协议默认值」补齐，最终请求地址由实现类拼（含版本段对齐）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RemoteModelMeta {

        /** 厂商基础地址 */
        private String baseUrl;

        /** 模型列表路径（baseUrl 之上） */
        private String modelsPath;

        /** 凭证 API Key（明文） */
        private String apiKey;
    }
}
