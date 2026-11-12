package io.zz.infra.seqno.codec;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 内置编码段策略注册表。新增段类型 = 加一个返回 {@link CodeSegmentRenderer} 的 @Bean，
 * {@link CodePatternParser} 会自动把它纳入模板白名单，无需改动渲染主流程。
 * <p>
 * 支持：date / seq / param / code / prefix / check / random；模板里的静态文本作为 const 段直接输出。
 */
@Configuration
public class CodeSegmentRenderers {

    private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final ConcurrentHashMap<String, DateTimeFormatter> FORMATTERS = new ConcurrentHashMap<>();

    @Bean
    public CodeSegmentRenderer dateSegmentRenderer() {
        return new CodeSegmentRenderer.Simple("date", (s, c) -> {
            String pattern = StringUtils.defaultIfBlank(s.getArg(), "yyyyMMdd");
            return c.getNow().format(FORMATTERS.computeIfAbsent(pattern, DateTimeFormatter::ofPattern));
        });
    }

    @Bean
    public CodeSegmentRenderer seqSegmentRenderer() {
        return new CodeSegmentRenderer.Simple("seq", (s, c) -> {
            String[] a = CodeArgs.split(s.getArg());
            int len = CodeArgs.intArg(a, 0, CodeArgs.seqLength(c.getScene()));
            int radix = CodeArgs.intArg(a, 1, 10);
            Zssert.check(len >= 1 && len <= 64, ResultCode.INVALID_PARAMS, "seq 段位数须在 1..64");
            Zssert.check(radix >= 2 && radix <= 36, ResultCode.INVALID_PARAMS, "seq 段进制须在 2..36");
            String v = Long.toString(c.getSeq(), radix);
            if (a.length > 2 && "U".equalsIgnoreCase(StringUtils.trimToEmpty(a[2]))) {
                v = v.toUpperCase(Locale.ROOT);
            }
            return StringUtils.leftPad(v, len, '0');
        });
    }

    @Bean
    public CodeSegmentRenderer paramSegmentRenderer() {
        return new CodeSegmentRenderer.Simple("param", (s, c) -> {
            String key = StringUtils.trimToEmpty(s.getArg());
            Zssert.checkStringNotEmpty(key, "模板 param 段缺少参数名");
            Object v = c.getParams() == null ? null : c.getParams().get(key);
            Zssert.checkNonNull(v, "模板参数缺失: " + key);
            return String.valueOf(v);
        });
    }

    @Bean
    public CodeSegmentRenderer codeSegmentRenderer() {
        return new CodeSegmentRenderer.Simple("code",
                (s, c) -> StringUtils.defaultString(c.getScene().getCode()));
    }

    @Bean
    public CodeSegmentRenderer prefixSegmentRenderer() {
        return new CodeSegmentRenderer.Simple("prefix",
                (s, c) -> StringUtils.defaultString(c.getScene().getPrefix()));
    }

    /**
     * 校验位：基于前面已渲染内容中的数字计算。mod11（加权，10 记为 X）或 luhn。
     */
    @Bean
    public CodeSegmentRenderer checkSegmentRenderer() {
        return new CodeSegmentRenderer.Simple("check", (s, c) -> {
            String alg = StringUtils.defaultIfBlank(s.getArg(), "mod11").toLowerCase(Locale.ROOT);
            String digits = c.getRendered().toString().replaceAll("\\D", "");
            Zssert.checkStringNotEmpty(digits, "check 段之前必须包含数字");
            return "luhn".equals(alg) ? luhn(digits) : mod11(digits);
        });
    }

    /**
     * 随机位：用于对外单号防遍历。注意含此段时预览与实际取号结果不同。
     */
    @Bean
    public CodeSegmentRenderer randomSegmentRenderer() {
        return new CodeSegmentRenderer.Simple("random", (s, c) -> {
            int n = CodeArgs.intArg(CodeArgs.split(s.getArg()), 0, 4);
            Zssert.check(n >= 1 && n <= 32, ResultCode.INVALID_PARAMS, "random 段位数须在 1..32");
            StringBuilder sb = new StringBuilder(n);
            for (int i = 0; i < n; i++) {
                sb.append(ALPHABET.charAt(ThreadLocalRandom.current().nextInt(ALPHABET.length())));
            }
            return sb.toString();
        });
    }

    private static String mod11(String digits) {
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            sum += (digits.charAt(i) - '0') * (digits.length() - i + 1);
        }
        int r = (11 - sum % 11) % 11;
        return r == 10 ? "X" : String.valueOf(r);
    }

    private static String luhn(String digits) {
        int sum = 0;
        boolean dbl = true;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (dbl) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            dbl = !dbl;
        }
        return String.valueOf((10 - sum % 10) % 10);
    }
}
