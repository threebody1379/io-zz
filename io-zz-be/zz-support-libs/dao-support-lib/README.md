# dao-support-lib

MyBatis-Plus 支撑库：多租户 / 组织数据隔离、敏感字段加密、查询防护、查询条件构造与分页转换、位掩码与 JSON 查询等能力都在这里，业务服务（infra / iam）只依赖本模块并按需配置即可。

- 自动装配入口：`io.zz.support.dao.config.MybatisPlusConfig`
  （`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`）
- 配置前缀：`io.zz.support.dao`
- 依赖：`common-support-lib`、`mybatis-plus-spring-boot4-starter`、`mybatis-plus-jsqlparser`、`spring-boot-starter-aspectj`

---

## 1. 接入

### 1.1 实体约定

业务实体继承基类，并照抄这套 Lombok 注解：

```
InsertEntity            feature / ext / creatorId / creator / createTime
├── InsertTenantEntity  + tenantId
│   └── UpsertTenantEntity  + modifierId / modifier / modifyTime
└── UpsertEntity        + modifierId / modifier / modifyTime（非租户版）
```

```java
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@TableName(value = "iam_account", autoResultMap = true)
public class Account extends UpsertTenantEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
}
```

`@TableId` **必须有**：`MybatisPlusConverterUtils.getFieldMapping()` 靠它把 `id` 合并进字段映射，缺失会导致按 id 查询直接报 `INVALID_PARAMS`。

### 1.2 最小配置

```yaml
io:
  zz:
    support:
      dao:
        db-type: MYSQL
        encrypt:
          enable: true
          key: <Base64，解码后 16/24/32 字节>   # 不配会启动失败
        query-limit:
          enable: true
          limit: 1021
        slow-query:
          enable: false
```

### 1.3 配置项总表

| 配置 | 默认值 | 说明 |
| --- | --- | --- |
| `db-type` | `MYSQL` | 传给 `PaginationInnerInterceptor` |
| `query-limit.enable` | `true` | 开启 `LimitInterceptor` |
| `query-limit.limit` | `1021` | 单条查询最大返回行数 |
| `slow-query.enable` | `false` | 开启慢查询告警 |
| `slow-query.threshold-millis` | `10000` | 慢查询阈值，单位毫秒 |
| `encrypt.enable` | `true` | 关闭后 `@EncryptField` 明进明出（仅本地排查） |
| `encrypt.key` | `null` | AES 密钥，Base64 的 16/24/32 字节 |

---

## 2. 能力

### 2.1 租户隔离（行级）

- 租户取自 `ZzDataIsolationContext`（ThreadLocal，由 web 层 `DataIsolationContextInterceptor` 写入，请求结束 clear）。
- `TenantHandler` 把租户值注入 SQL，INSERT 时自动补 `tenant_id`；实体没有 `tenant_id` 列的表自动跳过。
- 上下文缺失时兜底为 `-1`（系统租户），**不报错**。
- 跳过方式：Mapper 方法标 `@IgnoreTenantSelect`（`TenantInterceptor` 按 statementId 反射识别，仅对该 Mapper 方法放行）。**不支持标在 Service 方法上**：调用链级忽略粒度太粗，且异步线程不继承。

### 2.2 组织 / 数据权限隔离

`OrgDataIsolationHandler` 按 `DataScopeEnum` 生成过滤条件：

| 数据范围 | 生成条件 |
| --- | --- |
| `ALL` | 不过滤 |
| `ORG` | `org_id = ?` |
| `SELF` | `creator_id = ?` |
| `ORG_AND_CHILD` / `CUSTOM` | `org_id IN (allowOrgIds)` |

- 标识缺失时退化为 `col = -1`（恒 false，防越权）。
- 只作用于 SELECT / UPDATE / DELETE，**INSERT 不会自动补 `org_id`**，需业务自己填。
- 受控表 = 含 `orgId` 字段的实体 + `addOrgTables()` 显式注册。
- 跳过：Mapper 方法标 `@IgnoreOrgDataSelect`（`OrgDataIsolationInterceptor` 识别）。**不支持标在 Service 方法上**。

### 2.3 敏感字段加密（`@EncryptField`）

实体 String 字段只标一个注解即可，无需 `@TableField(typeHandler = ...)`：

```java
@EncryptField(maskType = MaskType.EMAIL)
private String email;
```

`EncryptInterceptor` 在 SQL 执行前加密参数、执行后**还原明文**（不污染调用方对象），查询返回时解密。算法为 `AES/GCM/NoPadding`，IV 由密钥派生（**确定性密文**，代价是相同明文密文相同，换来等值检索能力）。

`maskType` 只是给上层做脱敏展示用的语义标记，拦截器本身**不做脱敏**，读出来始终是完整明文。

| 支持 | 不支持（静默不加密 → 查不到） |
| --- | --- |
| `eq` / `ne` / `in` / `notIn` | `like` 系列、`gt/ge/lt/le`、`between` |
| `updateWrapper.set(列, 值)` | `setSql` / `apply` / `last` 等硬拼 SQL |
| 自定义 SQL 中与属性同名的参数 `#{email}` | 参数名与属性名不一致（`@Param("mail")`） |
| `insert` / `updateById` / `update(entity, wrapper)` | 结果映射到 VO / DTO / Map（拿到的是密文） |
| 分页 count、`= ''` 空值、DB 唯一约束 | 列被函数包裹（`LOWER(email) = ?`） |

后四类不支持的写法，拦截器会打 `warn` 提示"条件值不会被加密"。

**上线前必须做**：把存量明文刷成密文。历史明文读出来会保留原值（不报错），但按明文等值查询时用密文比对，会查不到。

**建表要留长度**：密文长度约 `(明文字节数 + 16) / 3 * 4`，明文 64 字符建议 `varchar(128)`。

### 2.4 查询防护

| 拦截器 | 行为 |
| --- | --- |
| `LimitInterceptor` | SELECT 且 SQL 无 limit 时改写 `RowBounds`，最大返回 `limit` 条；命中上限（size == limit）时告警 |
| `SlowQueryInterceptor` | 执行超时记录 SQL（Hikari 下会打印带参 SQL）并回调 |

### 2.5 查询条件构造

`CriteriaWrapper` + `@CriteriaField` 是与 ORM 解耦的中间层，最终由 `QueryWrapperHelper` 转成 MP 的 `QueryWrapper`：

```java
QueryWrapper<Account> wrapper = QueryWrapperHelper.fromBean(req, Account.class);
```

- 操作符：`EQ / NE / GT / GE / LT / LE / IN / NOT_IN / LIKE / BETWEEN / IS_NULL / IS_NOT_NULL / SW / EW / JSON / JSON_QUERY / ORDER / OR / AND / SELECT` 等（`FS`、`CONTAIN_ALL`、`NOT` 未实现，用到会抛 `UnsupportedOperationException`）。
- 请求参数可直接写 `field__OP` 形式（分隔符 `__`），如 `createTime__GE`。
- `@CriteriaField(field=..., operator=..., ignore=..., prefix=...)` 控制单字段行为，默认自动过滤空值。
- 排序字符串：`id__DESC`（`IPageReq.SORT_DELIMITER`），方向只认精确的 `DESC`，其它一律按 ASC。

### 2.6 分页与其它工具

- `PageConverter.toMybatis(req, clazz)` / `toResp(page, ...)`：分页入参出参互转，单页上限 30000，默认 20/1。
- `BitMask`：`feature` 位掩码的读写与 SQL 生成（`col = (col | mask)`、`(col & mask) > 0`），单测环境自动切 H2 函数。
- `MysqlJsonHelper`：JSON 列的 `JSON_SET` / `JSON_CONTAINS` / 字段提取。
- `MybatisPlusHelper.drainAll` / `pageRunAll`：按 id 游标分批遍历全表（批 1000），避免深分页。
- `MybatisPlusCacheHelper`：Guava `LoadingCache` 封装的 selectOne / 全量缓存。
- `RepairDataHelper`：批量修数工具（**默认只打印，置 `onlyPrint=false` 会真写库**）。

---

## 3. 风险与已知问题

按严重度排列，P0 会直接影响正确性或导致启动失败。

| 级别 | 问题 | 影响 | 规避 |
| --- | --- | --- | --- |
| P0 | `encrypt.enable` 默认 `true` 而 `key` 默认 `null` | 新服务不配 `encrypt.key` 直接启动失败 | 每个环境显式配置密钥，走配置中心 / 环境变量 |
| P0 | 加密字段不支持模糊与范围查询，且**不报错只打 warn** | `like` / `between` 恒返回空，容易误判为"没数据" | 避免在加密列上做模糊查询；关注 warn 日志 |
| P0 | 存量明文未刷密文 | 按明文等值查询查不到（登录等链路失效） | 上线前一次性刷密文 |
| P1 | 时间字段依赖数据库默认值填充 | `createTime` / `modifyTime` 由建表语句的 `DEFAULT CURRENT_TIMESTAMP` / `ON UPDATE CURRENT_TIMESTAMP` 填充，MyBatis-Plus **不做**自动填充（全仓无 `MetaObjectHandler`）。这**是设计意图** | 建表必须带对应默认值，否则时间为 null；不要误以为 MP 会填 |
| P1 | `LimitInterceptor` 改的是 `RowBounds` 不是 SQL LIMIT | 数据库仍全量执行并传输，仅在结果集层截断；且结果被**静默截到 1021 条**，只有恰好命中上限才告警 | 业务查询自带 limit；不要用它当分页 |
| P1 | 隔离上下文基于 ThreadLocal | `@Async` / 线程池内上下文为 null（退化为 `tenant_id = -1`、组织不过滤） | 异步入口重新设置上下文 |
| P1 | `RepairDataHelper` 会真写库 | 默认 `onlyPrint=true`；置 false 后若查询缩了字段，`updateById` 会把未查出的字段回写为 null | 只在明确需要时关闭 onlyPrint，且查全字段 |
| P1 | 加密字段重复挂载 typeHandler | 再配 `@TableField(typeHandler = ...)` 会二次加密 | 只标 `@EncryptField` |
| P2 | `dataScope` 缺省为 `SELF` | 登录后未显式设范围的账户，大多数查询被加成 `creator_id = ?`；且 `SELF` 依赖 `creator_id` 列，缺列会直接报错 | 登录后显式设置数据范围 |
| P2 | 组织受控表快照只计算一次 | 晚于首个 SQL 注册的实体不会被组织隔离 | 新增实体后调用 `addOrgTables()` |
| P2 | 排序方向静默降级 | 方向只认精确 `DESC`，拼错或小写按 ASC 处理，不报错 | 用常量而非手写字符串 |
| P2 | 静态缓存永不失效 | `converters`、CriteriaWrapper 注解缓存、加密的三个 `Class` / `MappedStatement` 缓存均常驻 | 热部署 / 多 ClassLoader 场景注意内存回收 |
| P2 | `SlowQueryInterceptor` 硬耦合 Hikari | 直接 import `HikariProxyPreparedStatement` 并反射 `h.statement`，换连接池会失败 | 换连接池时同步修改 |
| P2 | JSON 查询兼容性 | MySQL 5.7 不支持 JSON IN，降级为 `apply` 拼接；Boolean 的 EQ 硬拼 `true/false` | 明确数据库版本；涉及 JSON 的查询加集成测试 |
| P2 | SQL 注入面 | `CriteriaWrapper` 的 `column` / `function` 未做白名单校验；`BitMask.buildSql` 的列名无校验 | 这些参数只允许传常量，禁止拼接外部输入 |

---

## 4. 约定

1. 加密字段只标 `@EncryptField`，不要再加 `@TableField(typeHandler = ...)`。
2. 实体必须标 `@TableId`，否则按 id 的查询会失败。
3. 查询一律自带 limit，不要依赖 `LimitInterceptor` 兜底。
4. 涉及组织隔离的新实体，建表后确认 `orgId` 字段存在并按需 `addOrgTables()`。
5. 异步 / 线程池场景，进入时重新设置隔离上下文。
