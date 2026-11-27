package io.zz.sns.external.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.Jackson3TypeHandler;
import io.zz.support.dao.entity.InsertTenantEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 分析指标快照（append-only）。
 * <p>
 * 有 tenant_id，可独立按账号 / 指标类型 / 统计日期检索；不设 modifier* 列。
 * 指标本体放 metrics JSON，按 metricType + platform 反序列化为强类型对象，禁止按平台加指标列。
 * 不维护粉丝数 / 阅读量的实时汇总台账，业务查询只读最新快照。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sns_external_analysis_snapshot", autoResultMap = true)
public class AnalysisSnapshot extends InsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Account.Platform platform;

    /** 所属账号 sns_external_account.id */
    private Long accountId;

    private MetricType metricType;

    /** 指标归属日期 */
    private LocalDate statDate;

    /** 实际采集时间，同一统计日期可多次采集 */
    private LocalDateTime collectTime;

    /** 平台原始指标；按 metricType 强类型解析，不参与筛选 / 排序 */
    @TableField(typeHandler = Jackson3TypeHandler.class)
    private Map<String, Object> metrics;

    @Getter
    @AllArgsConstructor
    public enum MetricType {
        ACCOUNT_OVERVIEW("账号概览"),
        FAN("粉丝分析"),
        ARTICLE("内容分析"),
        MESSAGE("消息分析"),
        ;

        private final String desc;
    }
}
