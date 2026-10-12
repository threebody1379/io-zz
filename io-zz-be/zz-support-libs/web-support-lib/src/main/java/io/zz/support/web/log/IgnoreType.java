package io.zz.support.web.log;

import org.apache.commons.lang3.ArrayUtils;

import java.util.Set;

public enum IgnoreType {
    REQUEST,
    RESPONSE,
    BOTH;

    public static Set<IgnoreType> flat(IgnoreType[] types) {
        if (ArrayUtils.isEmpty(types)) {
            return Set.of();
        }
        Set<IgnoreType> innerTypes = Set.of(types);
        if (innerTypes.contains(BOTH)) {
            return Set.of(RESPONSE, REQUEST);
        }
        return innerTypes;
    }

    public static boolean isSilent(Set<IgnoreType> types) {
        return types.contains(REQUEST) && types.contains(RESPONSE);
    }

    public static boolean isIgnoreRequest(Set<IgnoreType> types) {
        return types.contains(REQUEST);
    }

    public static boolean isBothIgnoreRequest(Set<IgnoreType> aTypes, Set<IgnoreType> bTypes) {
        return aTypes.contains(REQUEST) && bTypes.contains(REQUEST);
    }

    public static boolean isIgnoreResponse(Set<IgnoreType> types) {
        return types.contains(RESPONSE);
    }

    public static boolean isBothIgnoreResponse(Set<IgnoreType> aTypes, Set<IgnoreType> bTypes) {
        return aTypes.contains(RESPONSE) && bTypes.contains(RESPONSE);
    }
}
