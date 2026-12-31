package io.zz.infra.seqno.codec;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 把编码模板解析为有序段列表并缓存。解析即校验：段类型白名单、日期格式、seq/随机位参数、段数上限等。
 * <p>
 * 模板语法（静态文本原样保留）：
 * <pre>
 *   ORD-${date:yyyyMMdd}-${seq:6}                 日期 + 6 位流水
 *   ${code}-${param:channel}-${seq:5:36:U}        场景码 + 业务参数 + 36 进制大写流水
 *   ${prefix:ORD}${date:yyyyMM}${seq:8}${check:luhn} 内联前缀 + 校验位
 *   ${seq}${random:4}                            随机位防遍历
 * </pre>
 * 模板必须且只能包含一个 seq 段，保证每次发号编码唯一。
 */
@Component
@RequiredArgsConstructor
public class CodePatternParser {

    public static final int MAX_TEMPLATE_LENGTH = 256;
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}]*)}");
    private static final int MAX_SEGMENTS = 50;
    private static final String DEFAULT_DATE_PATTERN = "yyyyMMdd";

    private final List<CodeSegmentRenderer> renderers;
    private final ConcurrentHashMap<String, CodePattern> cache = new ConcurrentHashMap<>();

    /**
     * 已注册的段类型（新增策略 Bean 即自动纳入白名单）。
     */
    public Set<String> supportedTypes() {
        return renderers.stream().map(CodeSegmentRenderer::type).collect(Collectors.toSet());
    }

    /**
     * 模板必填；解析即校验，空模板直接拒绝（兼容模式已下线）。
     */
    public CodePattern parse(String template) {
        Zssert.check(StringUtils.isNotBlank(template), ResultCode.INVALID_PARAMS, "编码模板不能为空");
        return cache.computeIfAbsent(template, this::doParse);
    }

    /**
     * 结构校验：模板只能由静态文本与 ${...} 段交替组成。
     * 静态文本不允许出现未闭合的 ${ 或多余的 }，段体不允许嵌套 ${；
     * 否则 ${date:yyyyMMdd}key}${param:${seq}key} 这类乱插入会被当成常量文本或参数名而漏过校验。
     */
    private static void validateStructure(String template) {
        Matcher m = PLACEHOLDER.matcher(template);
        int cursor = 0;
        while (m.find()) {
            checkStaticPart(template.substring(cursor, m.start()));
            Zssert.check(!m.group(1).contains("${"), ResultCode.INVALID_PARAMS,
                    "编码段不允许嵌套 ${，请检查: {}", m.group());
            cursor = m.end();
        }
        checkStaticPart(template.substring(cursor));
    }

    private static void checkStaticPart(String text) {
        Zssert.check(!text.contains("${"), ResultCode.INVALID_PARAMS,
                "编码模板存在未闭合的 ${，请检查: {}", text);
        Zssert.check(!text.contains("}"), ResultCode.INVALID_PARAMS,
                "编码模板静态文本中出现多余的 }，请检查: {}", text);
    }

    private CodePattern doParse(String template) {
        Zssert.check(template.length() <= MAX_TEMPLATE_LENGTH, ResultCode.INVALID_PARAMS,
                "编码模板长度不能超过 " + MAX_TEMPLATE_LENGTH);
        validateStructure(template);
        Set<String> allowed = supportedTypes();
        List<CodeSegment> segments = new ArrayList<>();
        DateGranularity granularity = DateGranularity.NONE;
        int seqCount = 0;
        int seqLength = 0;
        int seqRadix = 10;

        Matcher m = PLACEHOLDER.matcher(template);
        int cursor = 0;
        while (m.find()) {
            if (m.start() > cursor) {
                segments.add(constSegment(template.substring(cursor, m.start())));
            }
            String body = m.group(1).trim();
            Zssert.checkStringNotEmpty(body, "模板存在空占位符");

            String type;
            String arg;
            if (body.startsWith("params.")) {
                type = "param";
                arg = body.substring("params.".length());
            } else {
                int colon = body.indexOf(':');
                type = (colon < 0 ? body : body.substring(0, colon)).toLowerCase(Locale.ROOT);
                arg = colon < 0 ? "" : body.substring(colon + 1);
                if ("params".equals(type)) {
                    type = "param";
                }
            }
            Zssert.check(allowed.contains(type), ResultCode.INVALID_PARAMS,
                    "不支持的编码段类型: {0}", type);

            switch (type) {
                case "date" -> {
                    String pattern = StringUtils.defaultIfBlank(arg, DEFAULT_DATE_PATTERN);
                    try {
                        DateTimeFormatter.ofPattern(pattern);
                    } catch (IllegalArgumentException e) {
                        Zssert.check(false, ResultCode.INVALID_PARAMS, "日期格式非法: {0}", pattern);
                    }
                    DateGranularity g = DateGranularity.ofPattern(pattern);
                    if (g.getLevel() > granularity.getLevel()) {
                        granularity = g;
                    }
                }
                case "seq" -> {
                    String[] a = CodeArgs.split(arg);
                    int len = CodeArgs.intArg(a, 0, 0);
                    int radix = CodeArgs.intArg(a, 1, 10);
                    Zssert.check(len >= 0 && len <= 64, ResultCode.INVALID_PARAMS,
                            "seq 段位数须在 0..64，0 表示回退到默认位数");
                    Zssert.check(radix >= 2 && radix <= 36, ResultCode.INVALID_PARAMS,
                            "seq 段进制须在 2..36");
                    seqCount++;
                    seqLength = len;
                    seqRadix = radix;
                }
                case "check" -> {
                    String alg = StringUtils.defaultIfBlank(arg, "mod11").toLowerCase(Locale.ROOT);
                    Zssert.check("mod11".equals(alg) || "luhn".equals(alg), ResultCode.INVALID_PARAMS,
                            "check 段算法仅支持 mod11 / luhn");
                }
                case "random" -> {
                    int n = CodeArgs.intArg(CodeArgs.split(arg), 0, 4);
                    Zssert.check(n >= 1 && n <= 32, ResultCode.INVALID_PARAMS,
                            "random 段位数须在 1..32");
                }
                case "param" -> Zssert.checkStringNotEmpty(StringUtils.trimToEmpty(arg),
                        "模板 param 段缺少参数名");
                case "prefix" -> Zssert.checkStringNotEmpty(StringUtils.trimToEmpty(arg),
                        "模板 prefix 段缺少前缀文本，请写成 ${prefix:ORD}");
                default -> {
                    // code 等无参数段
                }
            }

            segments.add(CodeSegment.builder().type(type).arg(arg).build());
            cursor = m.end();
        }
        if (cursor < template.length()) {
            segments.add(constSegment(template.substring(cursor)));
        }

        Zssert.check(!segments.isEmpty(), ResultCode.INVALID_PARAMS, "编码模板不能为空");
        Zssert.check(segments.size() <= MAX_SEGMENTS, ResultCode.INVALID_PARAMS,
                "编码模板段数不能超过 " + MAX_SEGMENTS);
        Zssert.check(seqCount == 1, ResultCode.INVALID_PARAMS,
                "编码模板必须且只能包含一个 seq 段");

        return CodePattern.builder()
                .template(template)
                .segments(List.copyOf(segments))
                .granularity(granularity)
                .seqLength(seqLength)
                .seqRadix(seqRadix)
                .build();
    }

    private static CodeSegment constSegment(String text) {
        return CodeSegment.builder().type(CodeSegment.TYPE_CONST).text(text).build();
    }
}
