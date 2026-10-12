package io.zz.infra.sms.utils;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import io.zz.support.common.utils.RegexUtils;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;

import java.util.*;
import java.util.regex.Pattern;

public class MobileUtils {
    // 淘宝虚拟号
    // 明文格式为：[{11位手机号}+{-}+{4位(或更多)分机号}]，如13162834864-4414
    // 掩码格式为：[{3位数字}+{8位(或更多)掩码}+{¶}+{4位数字}]，如131nG53bzeF¶4414
    private static final Pattern VIRTUAL_MOBILE_PATTERN = Pattern.compile("^((\\d{11}-\\d{4,})|(\\d{3}.{8,}¶\\d{4}))$");
    private static final List<Pattern> MOBILE_PATTENS = ImmutableList.of(
            Pattern.compile("^\\d.{6,}¶\\d{4}$"),
            Pattern.compile("^\\d{3}.{4}\\d{4}$"),
            VIRTUAL_MOBILE_PATTERN,
            RegexUtils.MOBILE_PATTERN);

    private static final int MAX_LENGTH = 20;
    public static final String CHINA_COUNTRY_CODE = "86";
    private static final Map<String, String> COUNTRY_CODE_MAP = ImmutableMap.<String, String>builder()
            .put("86", "中国大陆")
            .put("852", "中国香港")
            .put("853", "中国澳门")
            .put("886", "中国台湾")
            .put("850", "朝鲜")
            .put("82", "韩国")
            .put("81", "日本")
            .put("855", "柬埔寨")
            .put("856", "老挝")
            .put("84", "越南")
            .put("60", "马来西亚")
            .put("65", "新加坡")
            .put("62", "印度尼西亚")
            .put("63", "菲律宾")
            .put("66", "泰国")
            .put("670", "东帝汶")
            .put("673", "文莱")
            .put("64", "新西兰")
            .put("61", "澳大利亚")
            .put("7", "俄罗斯")
            .put("44", "英国")
            .put("49", "德国")
            .put("48", "波兰")
            .put("33", "法国")
            .put("34", "西班牙")
            .put("351", "葡萄牙")
            .put("36", "匈牙利")
            .build();
    private static final Set<String> COUNTRY_CODES = COUNTRY_CODE_MAP.keySet();

    public static MobileParseResult parseMobile(String mobile) {
        MobileParseResult.MobileParseResultBuilder resultBuilder = MobileParseResult.builder()
                .originMobile(mobile);
        // 先去除特殊符号
        if (mobile.startsWith("+")) {
            mobile = StringUtils.stripStart(mobile, "+");
        }
        if (mobile.startsWith("0")) {
            mobile = StringUtils.stripStart(mobile, "0");
        }

        Optional<String> countryCodeOpt = COUNTRY_CODES.stream().filter(mobile::startsWith).findFirst();
        if (countryCodeOpt.isPresent()) {
            resultBuilder.countryCode(countryCodeOpt.get())
                    .pureMobile(StringUtils.substringAfter(mobile, countryCodeOpt.get()));
        } else {
            resultBuilder.countryCode(CHINA_COUNTRY_CODE)
                    .pureMobile(mobile);
        }
        // 超过最长长度，肯定无效
        if (mobile.length() > MAX_LENGTH) {
            return resultBuilder.isValid(false).build();
        }

        // 国际号码规则放宽，都视作有效
        if (!Objects.equals(resultBuilder.countryCode, CHINA_COUNTRY_CODE)) {
            return resultBuilder.isValid(true).build();
        }
        // 国内号码校验是否符合规则
        boolean isValidChineseMobile = MOBILE_PATTENS.stream().anyMatch(p -> p.matcher(resultBuilder.pureMobile).matches());
        boolean isVirtualMobile = VIRTUAL_MOBILE_PATTERN.matcher(resultBuilder.pureMobile).matches();
        return resultBuilder.isValid(isValidChineseMobile).isVirtual(isVirtualMobile).build();
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    @Builder
    public static class MobileParseResult {
        /**
         * 是否有效手机号
         */
        boolean isValid;

        /**
         * 是否虚拟手机号
         */
        boolean isVirtual;

        /**
         * 手机号码国际区号
         */
        String countryCode;

        /**
         * 不带区号的手机号
         */
        String pureMobile;

        /**
         * 原始手机号
         */
        String originMobile;

        public Boolean isInternational() {
            return isValid && !CHINA_COUNTRY_CODE.equals(countryCode);
        }

        public Boolean isNotVirtualAndValid() {
            return !isVirtual && isValid;
        }
    }
}
