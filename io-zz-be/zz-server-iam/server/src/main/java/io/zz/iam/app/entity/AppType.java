package io.zz.iam.app.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 应用类型：区分内部业务应用与外部接入应用。
 */
@Getter
@AllArgsConstructor
public enum AppType {
    INTERNAL("内部应用"),
    EXTERNAL("外部应用"),
    ;

    private final String desc;
}
