package io.zz.ecs.tms.entity.config;

import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.util.StringUtils;

/**
 * 顺丰丰桥接入参数，存在 {@code tms_supplier.ext} JSON 列（不单独建配置表）：
 * <pre>
 * {
 *   "partnerId": "顾客编码",
 *   "checkWord": "校验码",
 *   "monthlyCard": "月结卡号",
 *   "endpoint": "https://sfapi-sbox.sf-express.com/std/service",
 *   "expressTypeId": 1,
 *   "payMethod": 1,
 *   "phoneLast4": "0001"
 * }
 * </pre>
 * endpoint 留空默认生产地址；联调阶段务必显式配置沙箱地址，避免在真实环境误下单。
 * expressTypeId / payMethod 缺省均为 1（顺丰标快 / 月结），按签约产品调整。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SfConfig implements ILogisticsProviderConfig {

    public static final String PROD_ENDPOINT = "https://bspgw.sf-express.com/std/service";
    public static final String SANDBOX_ENDPOINT = "https://sfapi-sbox.sf-express.com/std/service";

    /** 顾客编码 partnerID */
    private String partnerId;
    /** 客户校验码 checkWord，仅参与签名，不随报文发送 */
    private String checkWord;
    /** 月结卡号 */
    private String monthlyCard;
    /** 网关地址，留空用生产地址 */
    private String endpoint;
    /** 顺丰产品编码 */
    private Integer expressTypeId;
    /** 付款方式：1 寄方月结 */
    private Integer payMethod;
    /** 收/寄件人电话后四位，路由查询按运单号校验时用 */
    private String phoneLast4;

    @Override
    public void check() {
        Zssert.checkStringNotEmpty(partnerId, "顺丰顾客编码(partnerId)未配置");
        Zssert.checkStringNotEmpty(checkWord, "顺丰校验码(checkWord)未配置");
    }

    public String endpoint() {
        return StringUtils.hasText(endpoint) ? endpoint : PROD_ENDPOINT;
    }

    public int expressTypeId() {
        return expressTypeId == null ? 1 : expressTypeId;
    }

    public int payMethod() {
        return payMethod == null ? 1 : payMethod;
    }
}
