# ADR-0004 物料主数据二期：条码包装层级、聚合并发控制、变更历史与检索

- 状态：已接受
- 日期：2026-11-18
- 归属：`docs/adr/master-data/`
- 延伸：`ADR-0003`（其结论继续有效，本 ADR 只做增量）

## 背景

`ADR-0003` 落地后，物料主数据在一期内已可独立维护。但对接种仓储 / 采购前，模型与接口仍有三个缺口：

1. 条码只有 `code / type / is_primary`，没有「该条码对应哪个计量单位」，扫到箱码无法折算数量，条码表与换算表互不相识。
2. 子表是「全量覆盖」语义，主表又没有版本号：并发编辑时后写者会用旧列表把前者删掉的子行「复活」。
3. 主数据没有任何变更历史（`modify_time` 只保留最后一次，属性值覆盖即丢），不满足治理要求。

## 决策

### 1. 条码增加包装层级（`unit_code`）

`md_material_barcode.unit_code` 表示该条码对应的计量单位，写入时校验：

- 为空则默认物料基础单位；
- 显式指定时，必须等于基础单位，或该物料已配置该辅助单位到基础单位的换算；
- 扫码后数量按 `1 × factor` 折算为基本单位数量。

不引入「包装层级 / 箱规」独立概念——箱规仍由 `md_material_unit_conversion` 表达，条码只声明「这个码代表哪个单位」，避免两套包装模型。

### 2. 聚合乐观锁（`md_material.version`）

- `md_material` 增加 `version int unsigned`，列表 / 详情返回，更新必须回传。
- 更新时（主表字段或任一子表有变更诉求）先执行 `update ... set version = version + 1 where id = ? and version = ?` 抢占版本；影响行数为 0 直接返回「已被他人修改，请刷新后重试」，**在写子表之前**拦截，避免半覆盖。
- 仅改子表的请求同样推进版本，保证「聚合粒度」的并发安全。
- 未引入 MyBatis-Plus `@Version` 插件（避免影响其它模块），用显式 CAS 语句表达；分类 / 单位 / 属性没有子表聚合，本期不加版本号。

### 3. 变更历史（`md_log`，物料/供应商日志合一）

- append-only 表，无 `tenant_id`（按规范从属父表），字段：`ref_type = MATERIAL`、`ref_id`（原 `material_id`）、`action(CREATE|UPDATE)`、`summary`（人类可读摘要）、`old_value(JSON)` / `new_value(JSON)`；不再存 `changed_fields`。
- 只在**实际发生变更**时追加（与事件同条件），`summary` 由前后快照 diff 得出（忽略技术字段），子表键（`barcodes / attrValues / unitConversions / attachments`）差异也会体现在摘要中。
- 快照为完整 `MaterialDTO`（含已装配子表），用于追溯与问题排查；不单独提供查询接口，由 `ListReq.needLogs = true` 在列表 / 详情中随物料装配（倒序，最多 10000 条），入口天然带租户隔离。
- 不替代事件：事件用于跨服务集成，历史表用于治理审计。

### 4. 子表入口查询强制父表归属校验

子表不建 `tenant_id` 时 `TenantHandler` 会跳过隔离，因此**以子表为入口**的查询必须先经父表确认归属，否则可凭他人 `materialId / categoryId` 跨租户读取：

- 条码 / 属性值 / 换算行 / 附件 / 变更日志 / 分类-属性绑定**都不提供独立查询接口**，统一由 `needBarcodes / needAttrValues / needUnitConversions / needAttachments / needLogs / needAttrs` 随物料或分类装配，入口天然带租户隔离（`detail` 默认装配，日志按需）。

该规则已同步写入 `docs/vibe/rules/be/zz-persistence.mdc`（「无 `tenant_id` 子表的越权防护」）。

### 5. 检索能力

`POST /material/page|list` 新增：

- `keyword`：同时匹配 `code / name / spec`（OR），用于按助记码或规格粗搜；
- `codeLike`：编码前缀 / 模糊搜索；
- `attrId`（+ 可选 `attrValue`）：按属性值反查物料，`attrValue` 为空表示「该属性有值即可」。

子表条件先解析出父 ID 再约束主表，主表查询天然带租户隔离。

### 6. 字段口径调整

- `md_material_attr_value.attr_value` 由 `varchar(512)` 放宽到 `varchar(2048)`，并补 `(attr_id, attr_value(64))` 索引支撑属性值反查。
  **不改为 `json` 列**：`INPUT / NUMBER / DATE` 存的是裸文本（不是合法 JSON 文档），`json` 列会直接拒写；若要改 `json` 必须把所有类型统一编码成 JSON 并对 DTO 做编解码，收益（可索引 / 可校验）不足以抵消契约复杂度。
- `md_material_unit_conversion.factor` 由 `decimal(20,6)` 调整为 `decimal(28,12)`，覆盖毫克 / 颗粒级换算。

## 后果

正向：

- 扫码 → 物料 + 单位 + 数量三者闭环，条码不再只是「物料的别名」。
- 并发编辑由「后写覆盖」变为「显式冲突」，全量覆盖语义的风险被收敛到版本号上。
- 主数据具备可追溯的变更历史，治理与排障有据可依。

代价与约束：

- 更新接口变更为**必须携带 `version`**，前端与调用方需要先读后写；重试同一份旧 payload 会被判定为冲突（这是有意的）。
- 每次有效变更多写一条历史快照，写放大与存储成本上升；快照含子表，单条可能到 KB 级，后续如需压缩可只存 diff。
- `attr_value` 仍是文本列，MULTI_SELECT 的 JSON 无法用 JSON 函数 / 多值索引查询，属性值检索依赖 `(attr_id, attr_value(64))` 前缀索引。
- 变更历史只覆盖物料聚合；分类 / 单位 / 属性的定义变更仍无历史（体量与频率低，暂不处理）。
