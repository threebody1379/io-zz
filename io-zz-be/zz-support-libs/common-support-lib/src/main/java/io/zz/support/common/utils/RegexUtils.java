package io.zz.support.common.utils;

import org.apache.commons.lang3.StringUtils;

import java.util.regex.Pattern;

public class RegexUtils {
    public final static String MOBILE_REGEX = "^1\\d{10}$";
    public final static String MOBILE_REGEX_MESSAGE = "手机号格式不正确";
    public final static Pattern MOBILE_PATTERN = Pattern.compile(MOBILE_REGEX);

    // 支持手机号明文和掩码，支持中国大陆和中国香港，支持带或不带区号
    public final static String MOBILE_PLAIN_MASK_REGEX = "^[86]*1\\d{2}.{4}\\d{4}|[852]*[5689].{7,}|[86]*.{7,}¶.{4}$";
    public final static String MOBILE_PLAIN_MASK_REGEX_MESSAGE = "手机号格式不正确";
    public final static Pattern MOBILE_PLAIN_MASK_PATTERN = Pattern.compile(MOBILE_PLAIN_MASK_REGEX);

    public static final String ID_NO_REGEX = "^(\\d{15}$|^\\d{18}$|^\\d{17}(\\d|X|x))$";
    public final static String ID_NO_REGEX_MESSAGE = "身份证格式不正确";
    public final static Pattern ID_NO_PATTERN = Pattern.compile(ID_NO_REGEX);

    public static final String COMPANY_LICENSE_NO_REGEX = "^(\\w{15}|\\w{18})$";
    public final static String COMPANY_LICENSE_NO_REGEX_MESSAGE = "营业执照号格式不正确";
    public final static Pattern COMPANY_LICENSE_NO_PATTERN = Pattern.compile(COMPANY_LICENSE_NO_REGEX);

    public static final String TEL_REGEX = "^((0\\d{2,3})-?)(\\d{7,8})?$";
    public final static String TEL_REGEX_MESSAGE = "固定电话格式不正确";
    public final static Pattern TEL_PATTERN = Pattern.compile(TEL_REGEX);

    public static final String EMAIL_REGEX = "^([-|\\w|/|+])+(\\.[-|\\w|/|+]+)*((¶@(\\.?[-|\\w])+)|(@([-|\\w])+((\\.\\w+)+)))$";
    public final static String EMAIL_REGEX_MESSAGE = "邮件格式不正确";
    public final static Pattern EMAIL_PATTERN = Pattern.compile(EMAIL_REGEX);

    public static final String HTTP_REGEX = "^(http|https)://([\\w.]+/?)\\S*$";

    public static final String REAL_NAME_REGEX = "^[\\u4E00-\\u9FA5]{2,32}$|^$";
    public static final String REAL_NAME_REGEX_MESSAGE = "姓名格式不正确";
    public final static Pattern REAL_NAME_PATTERN = Pattern.compile(REAL_NAME_REGEX);

    /**
     * 飞书审批号简易正则表达式, 4位年份+2位月份+2位日期+4位自增长数
     */
    public static final Pattern FEISHU_APPLY_NO_PATTERN = Pattern.compile("^20\\d{2}[0,1]\\d{7}$");

    /**常用的制表符*/
    public static final String WHITESPACE_CHARS = "\r\n\0\t\b" + StringUtils.SPACE;
}
