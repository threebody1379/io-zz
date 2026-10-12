package io.zz.support.cloud.server;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Server {
    String namespace;
    String servername;

    List<Instance> instances;


    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Instance {
        String url;
        String schema;
        String ip;
        Integer port;

        Map<String, Object> meta;
    }
}
