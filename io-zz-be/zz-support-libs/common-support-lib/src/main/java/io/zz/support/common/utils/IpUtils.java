package io.zz.support.common.utils;

import com.google.common.base.Strings;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;
import java.util.Objects;

@Slf4j
@UtilityClass
public class IpUtils {
    private static final String IP_V4_LOCALHOST = "127.0.0.1";
    private static final String IP_V6_LOCALHOST = "0:0:0:0:0:0:0:1";

    /**
     * 获取本机可用ip.
     * copy from https://blog.csdn.net/sinat_26814541/article/details/97760044
     *
     * @return
     * @throws Exception
     */
    public static String getLocalIpAddress() throws Exception {
        Enumeration<NetworkInterface> allNetInterfaces = NetworkInterface.getNetworkInterfaces();
        InetAddress ip;
        while (allNetInterfaces.hasMoreElements()) {
            NetworkInterface netInterface = allNetInterfaces.nextElement();
            // 过滤回环、虚拟、断开的网卡
            if (netInterface.isLoopback() || netInterface.isVirtual() || !netInterface.isUp()) {
                continue;
            }

            // 过滤虚拟机网卡
            if (netInterface.getDisplayName().contains("Virtual")) {
                continue;
            }

            // 过滤VPN
            if (netInterface.getDisplayName().contains("VPN")) {
                continue;
            }

            // 获取真实可用的网卡
            Enumeration<InetAddress> addresses = netInterface.getInetAddresses();
            while (addresses.hasMoreElements()) {
                ip = addresses.nextElement();
                if (ip != null && ip instanceof Inet4Address) { // 必须是IPv4
                    return ip.getHostAddress();
                }
            }
        }
        throw new UnsupportedOperationException("找不到本机IP");
    }

    /**
     * IP转long
     * https://blog.csdn.net/qushaming/article/details/100161792
     */
    public static long getIp2Long(String ip) {
        ip = ip.trim();
        String[] ips = ip.split("\\.");
        long ip1 = Long.parseLong(ips[0]) << 24;
        long ip2 = Long.parseLong(ips[1]) << 16;
        long ip3 = Long.parseLong(ips[2]) << 8;
        long ip4 = Long.parseLong(ips[3]);
        return ip1 + ip2 + ip3 + ip4;
    }

    /**
     * 判断ip是否在ip段
     * https://blog.csdn.net/qushaming/article/details/100161792
     */
    public static Boolean isIpInRange(String ip, String startIp, String endIp) {
        long ip2Long = getIp2Long(ip);
        return (getIp2Long(startIp) <= ip2Long) && (ip2Long <= getIp2Long(endIp));
    }

    /**
     * 判断ip是否在ip段, 支持ip格式eg: 10.10.58.*
     */
    public static Boolean isIpInRange(String ip, String ipSection) {
        String startIp = StringUtils.replace(ipSection, "*", "0");
        String endIp = StringUtils.replace(ipSection, "*", "255");
        return isIpInRange(ip, startIp, endIp);
    }

    public static boolean isLocalIp(String ip) {
        Objects.requireNonNull(ip);
        if (Strings.isNullOrEmpty(ip) || IP_V4_LOCALHOST.equals(ip) || IP_V6_LOCALHOST.equals(ip)) {
            return true;
        }
        try {
            return ip.equals(getLocalIpAddress());
        } catch (Exception e) {
            log.error("get local ip error!", e);
        }
        return false;
    }
}
