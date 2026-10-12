package io.zz.support.common.cloud.vo;

import lombok.*;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public
class ConfigDict {
    Long version;
    List<ConfigValue> values;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static
    class ConfigValue {
        private String code;
        private String value;
        private ValueType valueType;

        @Getter
        @AllArgsConstructor
        public enum ValueType {
            JSON_OBJECT("JSON"),
            TEXT("文本"),
            JSON_ARRAY("数组"),
            ;

            private final String desc;
        }
    }
}
