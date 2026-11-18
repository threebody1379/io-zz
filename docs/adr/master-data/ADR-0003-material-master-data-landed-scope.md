# ADR-0003 物料主数据落地口径（修订 ADR-0002 的条码、换算与编码）

- 状态：已接受
- 日期：2026-11-18
- 归属：`docs/adr/master-data/`
- 取代：`ADR-0002`（仅取代其「条码子表 / 单位换算 / 编码规则」相关结论；租户隔离、分类树 `id_path`、属性定义与取值分离、子表随父维护等结论继续有效）

## 背景

ADR-0002 处于「提议」状态时，`zz-server-mdm` 首版实现与设计产生偏离：

1. 条码从 `md_material_barcode` 表改成 `md_material.barcodes` JSON 列，唯一性靠每次保存对主表做 `JSON_CONTAINS` 全表扫描，且没有按条码查询的接口。
2. 单位换算出现两个真源：`md_unit.conversions`（单位级默认换算）与 `md_material_unit_conversion`（物料级），并给换算行加了 `to_unit_code` 冗余列；单位级换算允许任意方向（A→B 与 B→A 可并存甚至成环）。
3. 主档编码用雪花 ID（`IdWorker.getIdStr`）顶替，与「编码规则由主数据服务自持」不符。
4. 物料保存缺少引用/状态/必填校验；`isChanged` 恒为 true（`modifier` 在判定前赋值），只改子表时反而不发事件；也没有 `updateNullFields` 的显式置空入口。

本 ADR 固化修正后的口径，后续按此实现与评审。

## 决策

### 1. 条码独立成表，且建 `tenant_id`

`md_material_barcode`（`material_id` / `code` / `type` / `is_primary`）恢复为唯一真源，`md_material` 不再存 `barcodes`。

与 ADR-0002「子表不建 `tenant_id`」的差异在此处有意保留例外：

- 条码是**扫码反查**的检索键，不是只能随父访问的从属字段，符合 `zz-persistence.mdc` 中「可独立检索/管理才建 `tenant_id`」的正面条件；
- 有了 `tenant_id` 才能落地 `uk(tenant_id, code)`，把「租户内跨物料唯一」从服务层扫描变成数据库约束；
- 仍随物料 upsert 全量维护（传 `null` 不改、空列表清空），并发冲突时把唯一键异常翻译成 `INVALID_PARAMS`。

「每个物料最多一条主条码」MySQL 无部分唯一索引，仍由服务层保证，并在 ADR 中显式登记为已知代价。物料列表新增 `barcode` 精确查询条件，先查条码表拿 `materialId` 再约束主表，走 `uk(tenant_id, code)`。

### 2. 单位换算只保留物料维度、单向、无 `to_unit_code`

- 删除 `md_unit.conversions`：单位级默认换算与物料级换算语义重叠，双真源必然漂移，统一收敛到物料维度。
- 删除 `md_material_unit_conversion.to_unit_code`：目标单位恒为物料的 `base_unit_code`，落库即冗余，且在 `base_unit_code` 变更时会产生无法察觉的脏数据。
- 语义固定为「`1 from_unit_code = factor 基础单位`」，校验 `factor > 0`、辅助单位存在且启用、辅助单位与基础单位量纲一致、同物料辅助单位不重复（`uk(material_id, from_unit_code)` 兜底）。
- 物料已有换算行时禁止直接改 `base_unit_code`；确需变更先清空换算（同一次请求传 `unitConversions: []` 允许）。

### 3. 编码交给 infra 发号器（`SeqnoClient`）

主档编码不再用雪花 ID，统一走 `io.zz.support.common.cloud.SeqnoClient`，取号失败显式报错（不返回伪造编码）。场景编码：

| 场景 | 对象 | 参考模板 |
| --- | --- | --- |
| `MD_MATERIAL` | 物料 | `MD${date}${seq:6}` |
| `MD_MATERIAL_CATEGORY` | 分类 | `MDC${seq:6}` |
| `MD_UNIT` | 计量单位 | `MDU${seq:6}` |
| `MD_MATERIAL_ATTR` | 扩展属性 | `MDA${seq:6}` |

场景需在 infra 侧配置 `pattern` / `owner`（建议 `mdm-server`），未配置时创建接口按 `NETWORK_FAILURE` 失败——这是显式失败而不是降级。请求体仍允许传 `code`（历史数据导入/外部编码接入），创建后不可变，唯一性由 `uk(tenant_id, code)` 保证。

### 4. 写入校验口径

- **分类 / 单位引用**：物料只能引用 `ENABLE` 的分类与基础单位；分类的上级必须存在且启用。
- **单位禁用 / 改量纲**：被物料设为 `base_unit_code`、或被换算行引用（经主表做租户过滤）时，禁止禁用与改 `dimension`。
- **属性禁用**：已绑定分类或已有物料取值时禁止禁用。
- **属性适用范围**：未被任何分类绑定 = 全局可用；绑定后只在该分类及其子树生效。路径上**最近一级**绑定的 `is_required` 覆盖属性定义，`null` 表示继承。
- **属性取值**：`SELECT` 必须命中候选项，`MULTI_SELECT` 必须是候选项 JSON 数组，`NUMBER` / `DATE` 可解析，长度不超过 `attr_value` 列宽（512）。
- **效期一致性**：`expiry_managed = 1` 时 `shelf_life_days` 必填，且不允许负数。

### 5. 变更判定、显式置空与事件边界

- `isChanged` 必须在回填 `code` / `modifier` **之前**判定，并累计子表（条码 / 属性值 / 换算 / 附件）的增删改；只有实际变更才发 `MATERIAL_UPSERTED`。
- 四个 upsert 接口均接受 `updateNullFields`（实体属性名 → `EntityColumnUtils.columnOf` 转列名），并按实体可空列白名单校验：物料为尺寸重量 / `categoryId` / `shelfLifeDays`，属性为 `options`，分类与单位无可置空列（传值直接报错，避免 NOT NULL 列触发 SQL 异常）。
- 事件范围仍只有物料变更：分类 / 单位 / 属性暂无下游消费方，不为其发事件；后续需要时另开 ADR。

### 6. 分类树检索

`id_path` 保持「分号包裹、含自身」，子孙查询改为前缀匹配 `id_path LIKE '<父路径>%'` 并补 `(tenant_id, id_path)` 索引，替代原来的 `LIKE '%;id;%'` 前导通配（原写法无法走索引）。

### 7. 字段口径登记

- `length` / `width` / `height` 存 mm，`volume` 存 cm³，`weight` 存 kg；单位只体现在注释，字段名不加后缀（与现有表风格一致），跨系统接入时以本 ADR 为准。
- `volume` 独立维护，不由长宽高自动推导（异形包装无法用长宽高表达）。
- `weight` 口径为「1 个基础计量单位」的净重，不是整包毛重。
- `source` 一期为自由字符串（码表未定），接入 infra `dict` 后另开 ADR；`hazard_level` 走 Java 枚举并由 `web-options` 下发。

## 后果

正向：

- 扫码反查与条码唯一性都落到索引与唯一键上，保存路径不再对主表做 JSON 全表扫描。
- 换算只剩一个真源、一个方向，A→B / B→A 不一致与成环问题被结构性排除。
- 编码可配置、可追溯（发号流水在 infra），不再与数据库自增 ID 混为一谈。
- 属性必填与适用范围、单位/分类/属性的禁用引用检查在服务端闭环，前端不再是唯一防线。

代价与约束：

- `md_material_barcode` 成为「带 `tenant_id` 的子表」，与其它子表口径不同，评审时需要显式记住这一例外。
- 编码依赖 infra 可用性：发号器不可用或场景未配置时创建接口直接失败。
- 主条码唯一仍是服务层保证，并发下可能出现两条主条码（已知风险，后续可用生成列 + 唯一索引加固）。
- 本服务尚未发布，`mdm.sql` 直接维护为当前全量基线（不保留存量库迁移语句）；发布后任何表结构变更再按铁律 #12 补 `ALTER TABLE`。
