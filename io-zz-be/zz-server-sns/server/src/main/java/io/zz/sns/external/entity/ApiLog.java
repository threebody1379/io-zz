package io.zz.sns.external.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.dao.entity.InsertEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 第三方平台调用日志（append-only）。
 * <p>
 * 无 tenant_id，继承 {@link InsertEntity}：靠 accountId 间接隔离，以本表为入口的查询必须先经父账号确认归属。
 * requestSummary / error 均须脱敏后写入，token 等敏感字段禁止落库或写 ext。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_external_api_log", autoResultMap = true)
public class ApiLog extends InsertEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Account.Platform platform;

    /** 所属账号 sns_external_account.id，作为隔离入口 */
    private Long accountId;

    /** 平台接口标识，如 fetch_fans / publish_article */
    private String api;

    /** 请求摘要（脱敏） */
    private String requestSummary;

    private Status status;

    /** 耗时（毫秒） */
    private Integer costMs;

    /** 错误信息（脱敏） */
    private String error;

    @Getter
    @AllArgsConstructor
    public enum Status {
        SUCCESS("成功"),
        FAILURE("失败"),
        ;

        private final String desc;
    }
}
