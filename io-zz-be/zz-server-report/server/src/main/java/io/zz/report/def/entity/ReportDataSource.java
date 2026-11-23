package io.zz.report.def.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.mask.MaskType;
import io.zz.support.dao.entity.UpsertTenantEntity;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 报表数据源：由数据库表维护的 JDBC 数据源，启用后会被写入润乾 SPL 的外部配置，
 * SPL 里通过 {@code connect("code")} 引用。
 */
@Data
@SuperBuilder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "report_datasource", autoResultMap = true)
public class ReportDataSource extends UpsertTenantEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 数据源编码（租户内唯一），SPL 中 connect("code") 的名字，只允许字母/数字/下划线/中划线 */
    private String code;

    /** 数据源名称 */
    private String name;

    /** 数据库类型 */
    private DataSourceType type;

    /** 主机地址（OTHER 可为空，直接用 jdbcUrl） */
    private String host;

    /** 端口，空则用类型默认端口 */
    private Integer port;

    /** 数据库名（Oracle 为 service name，SQL Server 为 databaseName） */
    private String databaseName;

    /** 模式名，PostgreSQL/Oracle 等需要指定 schema 时填写 */
    private String schemaName;

    /** 完整 JDBC URL：填写后优先于 host/port/databaseName 拼接 */
    private String jdbcUrl;

    /** 驱动类：空则用类型默认驱动 */
    private String driverClass;

    /** 数据库连接用户名（目标库的登录名，非平台 IAM 账号） */
    private String username;

    /** 访问密码（加密存储；查询自动解密，对外输出打码） */
    @EncryptField(maskType = MaskType.GENERAL)
    private String password;

    /** 连接测试语句，空则按类型默认（select 1 / select 1 from dual） */
    private String testQuery;

    /** 额外连接属性（JSON 文本，预留给 SSL 等驱动参数；基础框架暂不解析） */
    private String params;

    private String description;

    /** 状态：ENABLE 参与 SPL 配置生成 / DISABLE 不生成 */
    private EnableEnum status;

    /** 显示顺序（升序） */
    private Integer priority;
}
