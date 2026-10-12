package io.zz.support.dao.mybatisplus.plugins.encrypt;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EncryptParamParserTest {

    @Test
    void shouldParseEqCondition() {
        String sql = "email = #{ew.paramNameValuePairs.MPGENVAL1} AND nick_name = #{ew.paramNameValuePairs.MPGENVAL2}";

        Map<String, List<String>> parsed = EncryptParamParser.parse(sql);

        assertEquals(List.of("MPGENVAL1"), parsed.get("email"));
        assertEquals(List.of("MPGENVAL2"), parsed.get("nick_name"));
    }

    @Test
    void shouldParseColumnWithAliasAndBacktick() {
        String sql = "`t`.`email`=#{ew.paramNameValuePairs.MPGENVAL1}";

        assertEquals(List.of("MPGENVAL1"), EncryptParamParser.parse(sql).get("email"));
    }

    @Test
    void shouldParseInCondition() {
        String sql = "email IN (#{ew.paramNameValuePairs.MPGENVAL1},#{ew.paramNameValuePairs.MPGENVAL2})";

        assertEquals(List.of("MPGENVAL1", "MPGENVAL2"), EncryptParamParser.parse(sql).get("email"));
    }

    @Test
    void shouldIgnoreLikeCondition() {
        String sql = "email LIKE CONCAT('%',#{ew.paramNameValuePairs.MPGENVAL1},'%')";

        assertTrue(EncryptParamParser.parse(sql).isEmpty(), "模糊匹配密文无意义, 不做处理");
    }

    @Test
    void shouldReturnEmptyForBlank() {
        assertTrue(EncryptParamParser.parse("  ").isEmpty());
    }

    @Test
    void shouldDetectLikeConditionOnEncryptColumn() {
        String sql = "email LIKE CONCAT('%',#{ew.paramNameValuePairs.MPGENVAL1},'%')";

        assertEquals(List.of("email -> LIKE 模糊匹配"),
                EncryptParamParser.unsupportedConditions(sql, Set.of("email")));
    }

    @Test
    void shouldDetectRangeConditionOnEncryptColumn() {
        assertEquals(List.of("email -> 范围比较"),
                EncryptParamParser.unsupportedConditions("email >= #{ew.paramNameValuePairs.MPGENVAL1}", Set.of("email")));
        assertEquals(List.of("email -> 范围比较"),
                EncryptParamParser.unsupportedConditions("email < #{ew.paramNameValuePairs.MPGENVAL1}", Set.of("email")));
        assertEquals(List.of("email -> BETWEEN"),
                EncryptParamParser.unsupportedConditions("email BETWEEN #{ew.paramNameValuePairs.MPGENVAL1} AND #{ew.paramNameValuePairs.MPGENVAL2}",
                        Set.of("email")));
    }

    @Test
    void shouldDetectFunctionWrappedEncryptColumn() {
        assertEquals(List.of("email -> 函数包裹"),
                EncryptParamParser.unsupportedConditions("LOWER(email) = #{ew.paramNameValuePairs.MPGENVAL1}", Set.of("email")));
        assertEquals(List.of("email -> 函数包裹"),
                EncryptParamParser.unsupportedConditions("CONCAT('prefix', email) = #{ew.paramNameValuePairs.MPGENVAL1}", Set.of("email")));
    }

    @Test
    void shouldNotWarnForSupportedConditions() {
        assertTrue(EncryptParamParser.unsupportedConditions("email = #{ew.paramNameValuePairs.MPGENVAL1}", Set.of("email")).isEmpty());
        assertTrue(EncryptParamParser.unsupportedConditions("email <> #{ew.paramNameValuePairs.MPGENVAL1}", Set.of("email")).isEmpty());
        assertTrue(EncryptParamParser.unsupportedConditions("email IN (#{ew.paramNameValuePairs.MPGENVAL1})", Set.of("email")).isEmpty());
        assertTrue(EncryptParamParser.unsupportedConditions("email IS NULL", Set.of("email")).isEmpty());
    }

    @Test
    void shouldNotWarnForOtherColumns() {
        String sql = "nick_name LIKE #{ew.paramNameValuePairs.MPGENVAL1} AND email = #{ew.paramNameValuePairs.MPGENVAL2}";

        assertTrue(EncryptParamParser.unsupportedConditions(sql, Set.of("email")).isEmpty(), "非加密列的模糊匹配无需告警");
        assertTrue(EncryptParamParser.unsupportedConditions(sql, Set.of()).isEmpty());
        assertTrue(EncryptParamParser.unsupportedConditions("  ", Set.of("email")).isEmpty());
    }
}
