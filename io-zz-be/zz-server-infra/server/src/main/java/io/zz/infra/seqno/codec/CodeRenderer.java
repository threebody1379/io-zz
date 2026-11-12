package io.zz.infra.seqno.codec;

import io.zz.infra.seqno.entity.SeqnoScene;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 编码渲染门面：发号（generate）与列表预览（assemble）共用同一个渲染入口，避免规则两处实现不一致。
 * <p>
 * 同时统一「周期键」语义：重置周期取 {@code min(resetType 精度, 模板日期精度)}，
 * 保证流水归零时编码里的日期片段一定已变化，从根本上避免重复编码。
 */
@Component
public class CodeRenderer {

    public static final int MAX_CODE_LENGTH = 128;
    private static final DateTimeFormatter BIZ_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final CodePatternParser parser;
    private final Map<String, CodeSegmentRenderer> renderers;

    public CodeRenderer(CodePatternParser parser, List<CodeSegmentRenderer> renderers) {
        this.parser = parser;
        this.renderers = renderers.stream()
                .collect(Collectors.toMap(CodeSegmentRenderer::type, Function.identity()));
    }

    public List<String> supportedTypes() {
        return parser.supportedTypes().stream().sorted().toList();
    }

    /**
     * 场景配置校验：模板语法 + 周期一致性。新增直接校验请求体；编辑时由调用方合并库中现有配置后校验。
     */
    public void validate(SeqnoScene scene) {
        CodePattern p = parser.parse(scene.getPattern());
        if (p == null && StringUtils.isNotBlank(scene.getDatePattern())) {
            try {
                DateTimeFormatter.ofPattern(scene.getDatePattern());
            } catch (IllegalArgumentException e) {
                Zssert.check(false, ResultCode.INVALID_PARAMS, "日期格式非法: {0}", scene.getDatePattern());
            }
        }
        DateGranularity tpl = p == null ? granularityOf(scene.getDatePattern()) : p.getGranularity();
        DateGranularity cfg = fromResetType(scene.getResetType());
        Zssert.check(cfg.getLevel() <= tpl.getLevel(), ResultCode.INVALID_PARAMS,
                "重置周期({0})不能细于编码日期精度({1})，否则同一段编码文本内流水归零会产生重复编码；请在模板中加入更细的日期段或改用更粗的重置周期",
                cfg, tpl);
    }

    /**
     * 渲染单个编码。
     */
    public String render(SeqnoScene scene, long seq, LocalDateTime now, Map<String, Object> params) {
        CodePattern pattern = parser.parse(scene.getPattern());
        String code;
        if (pattern == null) {
            code = legacy(scene, seq, now);
        } else {
            CodeContext ctx = CodeContext.builder()
                    .scene(scene)
                    .seq(seq)
                    .now(now)
                    .params(params == null ? Map.of() : params)
                    .rendered(new StringBuilder())
                    .build();
            StringBuilder sb = ctx.getRendered();
            for (CodeSegment seg : pattern.getSegments()) {
                if (CodeSegment.TYPE_CONST.equals(seg.getType())) {
                    sb.append(seg.getText());
                    continue;
                }
                CodeSegmentRenderer r = renderers.get(seg.getType());
                Zssert.checkNonNull(r, "不支持的编码段类型: " + seg.getType());
                sb.append(r.render(seg, ctx));
            }
            code = sb.toString();
        }
        Zssert.check(code.length() <= MAX_CODE_LENGTH, ResultCode.INVALID_PARAMS,
                "生成编码超过 " + MAX_CODE_LENGTH + " 字符，请缩短模板");
        return code;
    }

    /**
     * 当前周期键；null 表示永不重置。周期变化时由调用方把流水归位到 seqStart。
     */
    public String periodKey(SeqnoScene scene, LocalDateTime now) {
        return effectiveGranularity(scene).periodKey(now);
    }

    /**
     * 流水表里的业务日期串：有周期键则用周期键，否则退化为 yyyyMMdd。
     */
    public String bizDate(SeqnoScene scene, LocalDateTime now) {
        String key = periodKey(scene, now);
        return key == null ? now.format(BIZ_DATE_FMT) : key;
    }

    /**
     * 流水号上界（不含），用于发号前的溢出校验。
     */
    public long seqCapacity(SeqnoScene scene) {
        CodePattern p = parser.parse(scene.getPattern());
        if (p == null) {
            return CodeArgs.capacity(10, CodeArgs.seqLength(scene));
        }
        int len = p.getSeqLength() > 0 ? p.getSeqLength() : CodeArgs.seqLength(scene);
        return CodeArgs.capacity(p.getSeqRadix(), len);
    }

    /**
     * 兼容模式：prefix + datePattern + 左补零流水（模板为空时）。
     */
    private String legacy(SeqnoScene scene, long seq, LocalDateTime now) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.isNotBlank(scene.getPrefix())) {
            sb.append(scene.getPrefix());
        }
        if (StringUtils.isNotBlank(scene.getDatePattern())) {
            sb.append(now.format(DateTimeFormatter.ofPattern(scene.getDatePattern())));
        }
        sb.append(StringUtils.leftPad(String.valueOf(seq), CodeArgs.seqLength(scene), '0'));
        return sb.toString();
    }

    private DateGranularity effectiveGranularity(SeqnoScene scene) {
        CodePattern p = parser.parse(scene.getPattern());
        DateGranularity tpl = p == null ? granularityOf(scene.getDatePattern()) : p.getGranularity();
        DateGranularity cfg = fromResetType(scene.getResetType());
        return DateGranularity.byLevel(Math.min(cfg.getLevel(), tpl.getLevel()));
    }

    private static DateGranularity granularityOf(String datePattern) {
        return StringUtils.isBlank(datePattern) ? DateGranularity.NONE : DateGranularity.ofPattern(datePattern);
    }

    private static DateGranularity fromResetType(SeqnoScene.ResetType resetType) {
        if (resetType == null) {
            return DateGranularity.NONE;
        }
        return switch (resetType) {
            case YEARLY -> DateGranularity.YEAR;
            case MONTHLY -> DateGranularity.MONTH;
            case DAILY -> DateGranularity.DAY;
            default -> DateGranularity.NONE;
        };
    }
}
