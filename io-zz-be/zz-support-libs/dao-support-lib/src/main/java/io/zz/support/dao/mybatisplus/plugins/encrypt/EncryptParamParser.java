package io.zz.support.dao.mybatisplus.plugins.encrypt;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 Wrapper 生成的条件片段中解析「列名 → 条件参数名」，只解析等值条件（{@code = / != / IN}）。
 * <p>
 * MP 生成的片段形如 {@code email = #{ew.paramNameValuePairs.MPGENVAL1}}，
 * 而条件值本身存放在 {@code wrapper.paramNameValuePairs} 里，两者只能靠片段文本关联。
 */
final class EncryptParamParser {

    /**
     * 加密列上无法生效的条件：密文既不能模糊匹配、也没有大小顺序，被函数包裹后同样无法比对。
     * 这些条件的值不会被加密，与库中的密文永远匹配不上，属于"静默查不到"，需要显式告警。
     * 模板中的 %s 为列名。
     */
    private static final String[] UNSUPPORTED_TEMPLATES = {
            "\\b%s\\s+(?:NOT\\s+)?LIKE\\b",
            "\\b%s\\s*(?:>=|<=|>|<(?![>=]))",
            "\\b%s\\s+(?:NOT\\s+)?BETWEEN\\b",
            "\\b\\w+\\s*\\(\\s*(?:[^\\s()]+[\\s,]+)*%s\\b"
    };
    private static final String[] UNSUPPORTED_DESCRIPTIONS = {"LIKE 模糊匹配", "范围比较", "BETWEEN", "函数包裹"};

    private static final Map<String, List<Pattern>> UNSUPPORTED_PATTERN_CACHE = new ConcurrentHashMap<>(16);

    private static final Pattern PARAM_REF_PATTERN = Pattern.compile("#\\{ew\\.paramNameValuePairs\\.(\\w+)\\}");
    private static final Pattern EQ_PATTERN = Pattern.compile("([\\w.`]+)\\s*(?:=|!=|<>)\\s*#\\{ew\\.paramNameValuePairs\\.(\\w+)\\}",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IN_PATTERN = Pattern.compile("([\\w.`]+)\\s+IN\\s*\\(([^()]*)\\)",
            Pattern.CASE_INSENSITIVE);

    private EncryptParamParser() {
    }

    static Map<String, List<String>> parse(String sqlSegment) {
        Map<String, List<String>> columnParams = new HashMap<>(4);
        if (sqlSegment == null || sqlSegment.isBlank()) {
            return columnParams;
        }
        Matcher eqMatcher = EQ_PATTERN.matcher(sqlSegment);
        while (eqMatcher.find()) {
            columnParams.computeIfAbsent(normalizeColumn(eqMatcher.group(1)), key -> new ArrayList<>(2)).add(eqMatcher.group(2));
        }
        Matcher inMatcher = IN_PATTERN.matcher(sqlSegment);
        while (inMatcher.find()) {
            List<String> paramNames = columnParams.computeIfAbsent(normalizeColumn(inMatcher.group(1)), key -> new ArrayList<>(2));
            Matcher refMatcher = PARAM_REF_PATTERN.matcher(inMatcher.group(2));
            while (refMatcher.find()) {
                paramNames.add(refMatcher.group(1));
            }
        }
        return columnParams;
    }

    /**
     * 找出加密列上不被支持的条件，描述形如 {@code email -> LIKE 模糊匹配}
     *
     * @param sqlSegment     Wrapper 的条件/set 片段
     * @param encryptColumns 加密列名
     */
    static List<String> unsupportedConditions(String sqlSegment, Set<String> encryptColumns) {
        List<String> conditions = new ArrayList<>(2);
        if (sqlSegment == null || sqlSegment.isBlank() || encryptColumns == null || encryptColumns.isEmpty()) {
            return conditions;
        }
        for (String column : encryptColumns) {
            List<Pattern> patterns = unsupportedPatterns(column);
            for (int i = 0; i < patterns.size(); i++) {
                if (patterns.get(i).matcher(sqlSegment).find()) {
                    conditions.add(column + " -> " + UNSUPPORTED_DESCRIPTIONS[i]);
                }
            }
        }
        return conditions;
    }

    private static List<Pattern> unsupportedPatterns(String column) {
        return UNSUPPORTED_PATTERN_CACHE.computeIfAbsent(column, EncryptParamParser::buildUnsupportedPatterns);
    }

    private static List<Pattern> buildUnsupportedPatterns(String column) {
        String quoted = Pattern.quote(column);
        List<Pattern> patterns = new ArrayList<>(UNSUPPORTED_TEMPLATES.length);
        for (String template : UNSUPPORTED_TEMPLATES) {
            patterns.add(Pattern.compile(String.format(template, quoted), Pattern.CASE_INSENSITIVE));
        }
        return List.copyOf(patterns);
    }

    /**
     * 去掉反引号与表别名：{@code `t`.`email`} → {@code email}
     */
    static String normalizeColumn(String column) {
        String normalized = column.replace("`", "");
        int index = normalized.lastIndexOf('.');
        return index > 0 ? normalized.substring(index + 1) : normalized;
    }
}
