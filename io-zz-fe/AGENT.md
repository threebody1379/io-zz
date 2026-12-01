# AGENT.md

本文件沉淀 `apps/web-antd` 中 **system/iam 业务域**（组织/用户/角色/资源/应用；岗位主档在 system/mdm）与 **system/infra 业务域**（验证码/邮件等）的页面结构与 API 编码规范。
新增、修改、评审同类页面时，以本文约定为基准，保持风格统一。

## 0. AI 上下文资产（docs/vibe）

本仓库前后端的 AI 上下文资产（规则 / 技能 / 关联关系）统一维护在 `docs/vibe/`：

- 前端规则章节映射与拆分建议：`docs/vibe/rules/fe/README.md`；已从代码提炼的通用规则正文：`docs/vibe/rules/fe/zz-fe-core.mdc`、`zz-fe-api.mdc`、`zz-fe-page.mdc`、`zz-fe-detail-form.mdc`（本文下方 §1–§9 的域特有细节仍以此文件为准）
- 前端通用技能（标准模块脚手架）：`docs/vibe/skills/fe/zz-fe-module/`（含 `SKILL.md` + `api.ts.tpl` / `index.vue.tpl` / `detail.vue.tpl` / `upsert.vue.tpl`）；技能现状与计划：`docs/vibe/skills/fe/README.md`

新增、修改前端约定时，除更新本文外，同步更新上述索引文档，避免 AI 上下文与代码实现漂移。

## 1. 工程上下文

- Monorepo（pnpm workspace），核心应用为 `apps/web-antd`，技术栈：Vue 3 `<script setup lang="ts">` + Ant Design Vue 4 + Vben 5 全家桶（`@vben/*`）。
- 后端为多个独立服务（infra-server / iam-server），接口一律 **POST + JSON body**；鉴权/拦截由 `src/api/request.ts` 的 `requestClient` 统一封装，页面不感知。
- **接口定义获取**：编写 `system/infra` 相关代码时访问 `http://localhost:8091/v3/api-docs` 获取后端接口定义；编写 `system/iam` 相关代码时访问 `http://localhost:8092/v3/api-docs` 获取后端接口定义。
- 路径别名：`#/xxx` => `src/xxx`（见 `apps/web-antd/package.json` imports 与 `tsconfig.json` paths）。
- 代码规范：antfu 风格（import 排序由 oxlint/eslint 保证），中文注释；时间展示统一 `#/utils/time` 的 `formatDateTime`（`yyyy-MM-dd HH:mm:ss`）。

## 2. 目录与文件组织

```
src/api/
  common.ts            # 通用类型/字典（EnableStatus、PageParams、PageResult、BaseDTO、WebOption、cachedWebOptions）
  system/index.ts      # barrel：按域 re-export（iam 下各模块 + menu）
  system/iam/<domain>.ts  # 单个业务模块的全部接口（类型 + 字典 + API 函数）
src/views/system/iam/<domain>/
  index.vue            # 列表/主页面（承载查询、表格、抽屉编排）
  detail.vue           # 详情抽屉内容组件（接收 :id prop，自加载详情）
  upsert.vue           # 新增/修改表单抽屉内容组件（emit cancel/success）
  (role 域另有) permission.vue / scope.vue / basic-info.vue   # 授权等子抽屉
src/components/         # 通用组件目录：需要上传/裁剪/异步导出等通用能力时先查这里，已有则复用
  async-export/AsyncExportButton.vue # 异步导出按钮（提交后台任务 + 统一提示 + 跳转下载中心）
  list-page/QueryCard.vue          # 列表页查询卡片（条件 + 查询/重置/更多 + #tip）
  list-page/TableCard.vue          # 列表页表格卡片（#actions 左上角按钮、#extra 右侧信息）
  uploader/BackendUploader.vue     # 通用文件上传（OSS，支持多选）
  uploader/CropBackendUploader.vue # 图片上传（选图→按比例裁剪→OSS）
src/utils/
  time.ts              # formatDateTime / DATE_TIME_FORMAT（详情展示时间必须用它）
  org.ts               # normalizeOrgIds：将树节点对象或数字混合的 ID 列表归一化为 number[]
```

- 页面 import 一律从 `#/api` 顶层取类型与函数（barrel 已聚合），**不要**跨模块目录深层相对 import；通用组件从 `#/components/...` 引入。
- **通用组件先查 `src/components/`**：列表页一律复用 `list-page/QueryCard.vue` + `list-page/TableCard.vue`（见 §3.1）；**异步导出（提交后台任务 → 生成文件 → 下载中心取件）一律复用 `async-export/AsyncExportButton.vue`**（见 §3.1 与 §7）；需要上传/裁剪等通用能力时优先复用 `uploader/BackendUploader.vue`（通用文件）/ `uploader/CropBackendUploader.vue`（图片，`crop-aspect-ratio` 必填，`@success` 回传 `OssUploadResp`），不要再自写或引第三方；表单图片字段的标准用法（预览 + 按钮开 Modal 装载上传组件、`previewUrl || url` 回填表单）参照 `views/_core/profile/base-setting.vue`、`views/agent/agent/dsl/upsert.vue`、`views/ecs/goods/brand/upsert.vue`。
- API 文件以「模块」为粒度：类型、web-options 字典、查询/详情/保存函数集中在一个 `<domain>.ts`，文件顶部用大段 `/** */` 记录后端契约要点。

## 3. 页面形态（index.vue）

按业务复杂度二选一，均在 `system` 模块内已有实现可参照：

### 3.1 简单列表页（post / app / org / ecs / report 等）

无头布局：`<Page>` 不传 `title/description`（头部自动不渲染，页面打开即卡片内容）；**查询区与表格必须拆成两个卡片**，分别复用 `#/components/list-page/QueryCard.vue` 与 `TableCard.vue`：

```vue
<Page>
  <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
    <!-- 条件项直接写 Form.Item label + 控件：class="w-40~w-56"、allow-clear、@press-enter -->
    <template #tip><!-- 页面级筛选/业务提示 --></template>
  </QueryCard>

  <TableCard>
    <!-- 表格左上角按钮组 -->
    <template #actions><Button type="primary">新增xxx</Button></template>
    <!-- 右上角信息（已选数量 / 统计） -->
    <template #extra>...</template>
    <Table :columns="columns" :data-source="records" :loading="loading"
      :pagination="{...}" row-key="id" :scroll="{ x: ... }" @change="handleTableChange">
      <template #bodyCell="{ column, record }"> ... </template>
    </Table>
  </TableCard>
  <!-- 新增/修改/详情 Drawer（见 §5） -->
</Page>
```

- 查询/重置按钮由 `QueryCard` 内部渲染（条件区下方右对齐），页面不再手写 `Form` 尾部按钮 `Space`；条件项按控件自身宽度自适应换行，超过两行自动「更多 / 收起」（`visibleRows` 可调）。
- 表格级按钮统一放 `TableCard` 的 `#actions`，右侧信息放 `#extra`；页面不再手写 `<div class="mb-3 flex justify-end">` 或 `border-t border-muted pt-3` 操作行。
- 参照实现：`views/ecs/**/index.vue`（member / goods / pay）、`views/report/**/index.vue`（designer / dataset / datasource / category），以及 `views/flow/**`、`views/agent/**`、`views/system/{iam,infra}/**` 下各列表页（均已按此布局改造）。
- 表格不设 `size`（默认尺寸，树表同样）；行内 `Button size="small"` 保留。同一页面若有「嵌入抽屉」分支（`embedded`），该分支也用 `QueryCard` + `TableCard`，不要保留单 `Card` 旧写法。
- **异步导出统一用 `#/components/async-export/AsyncExportButton.vue`**：页面只提供 `submit`（调后端「提交即返回」的导出接口），组件负责 `loading` 防重复提交、统一成功文案「导出任务已提交，请稍后到下载中心查看」以及提示内的「去下载中心」跳转（`/system/infra/dts-task`）。页面**不要**再自写 `exporting` ref + `message.success`；导出取数上限由服务端决定，**不要**把表格预览的 `limitSize`（如 100）透给导出接口。

```vue
<TableCard>
  <template #actions>
    <AsyncExportButton :submit="submitExport" />   <!-- 默认文案「导出」，可选 text/type/size/disabled -->
  </template>
</TableCard>
```

```ts
/** 页面侧只做「提交任务」这一件事 */
function submitExport() {
  return exportXxxAsyncApi({ ...buildFilterParams() });
}
```

### 3.2 左右分栏页（user）

容器不用 `Page`，改为满高双栏：

```vue
<div class="h-full p-4">
  <Row :gutter="16" class="h-full">
    <Col :span="6" class="h-full">  <!-- 左侧筛选树/筛选卡 -->
      <Card class="h-full" title="组织机构"> ... </Card>
    </Col>
    <Col :span="18" class="h-full"> <!-- 右侧列表 -->
      <Card class="h-full" title="用户列表"> ... </Card>
    </Col>
  </Row>
  <!-- 抽屉们 -->
</div>
```

要点：
- 左侧 `a-tree`（FieldNames = `{ children, key: 'id', title: 'name' }`，`tree-data` 直接吃后端树结构），点选后列表以 `orgId: 节点.id` 过滤（直属部门精确匹配）；卡片 `#extra` 放“查看全部”。
- 右侧卡片 `#extra` 展示当前过滤范围等文本（用 `text-text-tertiary`）。
- 查询走**后端分页**：`pager = reactive({ current, pageSize })`，`handleTableChange` 同步回写；参数对象只放有值字段（见 §6.5）。
- 分页配置统一：`showSizeChanger: true`、`showTotal: (t) => \`共 ${t} 条\``。

### 3.3 树表 + 多抽屉（role / goods 分类 / report 分类）

- `<Page>` 下同样 `QueryCard` + `TableCard` 两卡片，表格为树形（`row-key="id"`、`:pagination="false"`、`:expanded-row-keys` 默认全展开）。
- 数据量小/名称后端精确匹配时，查询可做**本地过滤**（`computed` 递归过滤树），过滤后仍保留含命中子节点的父节点；`handleSearch` 保留空实现承接 `QueryCard` 事件。
- 每个右侧抽屉独立 `openXxx/id` ref；行内操作**平铺 `type="link"` 小按钮**（勿用嵌套 Dropdown，避免树表行定位问题）。
- 详情抽屉 footer 放“修改/授权”等跳转按钮，需“先关详情再开目标抽屉”（`goEditFromDetail` 模式）。

## 4. 详情展示规范（detail.vue）

### 4.1 结构约定

- 子组件形态：`defineProps<{ id?: number }>()`，`watch(() => props.id, async (id) => {...}, { immediate: true })` 自加载；
  `id` 非法（undefined/非正整数）时清空 `detailData`。外层套 `Spin :spinning="loading"`，主数据 `ref<null | DTO>(null)`。
- 只读展示，**不再使用 `a-descriptions` 表格样式**。改用「分组 section + 信息块」展示：

```vue
<section>
  <div class="mb-3 flex items-center gap-2">
    <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
    <span class="text-sm font-semibold">业务信息分组标题</span>
  </div>
  <div class="grid grid-cols-2 gap-x-6 gap-y-4">
    <!-- 单个字段：占 1 格；希望独占一行加 col-span-2 -->
    <div>
      <div class="text-xs text-muted-foreground">字段名</div>
      <div class="mt-1 break-all text-sm">{{ ... || '-' }}</div>
    </div>
  </div>
</section>
```

- 分组间用**虚线分隔**（顶部写 `<div class="my-5 border-t border-dashed border-border"></div>`，首个分组前不加）。
- 常见分组顺序：业务信息（名称/编码/状态等）→ 授权/关联信息（角色：权限信息；用户：机构/岗位/角色等）→ **系统信息**。

### 4.2 约定清单（已在 iam 各详情页统一执行）

- **不展示主键 ID**，也不展示 `creatorId/modifierId/tenantId` 等内部编号；业务关联只展示**名称**（上级部门/上级资源等通过加载树/列表建 `Map<id, name>` 反查，查不到回退 `-`）。
- 分组标题前有 4px 主色竖条（`bg-primary` 样式块），标题 `text-sm font-semibold`。
- 枚举字段不裸展示 code：状态用 `a-tag`（`ENABLE → success / DISABLE → error`）；其余枚举统一映射为字典中文文本（`xxText()` 函数）。
- 时间字段一律 `formatDateTime(...)`（`-` 兜底）；空值统一显示 `-`。
- 系统信息分组固定字段：创建人 / 创建时间 / 修改人 / 修改时间（无 ID、无租户）。
- 信息块中换行长文本 `break-all`；标签/Tag 类信息可用 `flex flex-wrap items-center gap-1`。

## 5. 表单规范（upsert.vue）

- 子组件形态：`defineProps<{ id?: number }>()` + `defineEmits<{ cancel: []; success: [] }>()`。
  `watch(() => props.id, ...)` 判断 `isEdit`（`id 合法正整数`）→ 编辑时拉详情回填；新增时重置默认值。
  保存成功 `emit('success')`、取消 `emit('cancel')`，**关闭抽屉/刷新列表由父级负责**。
- 外层 `Spin`，`Form` 统一 `:label-col="{ span: 5 }" :wrapper-col="{ span: 19 }"`；
  按钮区 `Space`：保存（`:loading="saving"` type=primary）+ 取消；或右上右下 flex justify-end。
- 校验 `editRules: Record<string, RuleObject | RuleObject[]>`（`required` + `trigger: 'blur'/'change'`）；
  **编辑模式密码等字段可放宽为非必填**（computed 按 `isEdit` 生成 rules）。
- 说明性文字用两种方式：表单上方 `a-alert`（show-icon info + `#description` 无序列表，如 `mdm/org/post` 的岗位说明）；字段 `#extra` 放 `text-xs text-text-tertiary` 提示（如“登录账号创建后不可修改”）。
- 业务标识字段（编码/用户名/账号）**编辑模式禁用**（`:disabled="isEdit"`），并在 #extra 说明“创建后不可修改”。
- 候选数据（应用/机构树/岗位/角色下拉）在 watch 内 `Promise.all` 并发加载，各自 try/catch，失败不影响主流程；加载中给 Select `:loading`。
- 关联多选：机构树用 `a-tree-select`（递归转 `{ title: name, value: id, children }`，`tree-default-expand-all`）；岗位走主数据岗位列表（提交 code）、角色用平铺全量做 `a-select mode="multiple"`。

## 6. API 风格（src/api/system/iam/<domain>.ts）

### 6.1 URL 与动词

- 全部 **POST**，路径以资源语义命名：`/{domain}/page`、`/{domain}/list`、`/{domain}/tree`、`/{domain}/detail`、`/{domain}/upsert`、`/{domain}/web-options`。
- `upsert` 为幂等新增/修改：**带 `id` 即更新、不带即新增**；对应后端无独立的 create/update。
- 函数命名：`getXxxPageApi` / `getXxxListApi` / `getXxxTreeApi` / `getXxxDetailApi(id)` / `upsertXxxApi` / `getXxxXxxOptions`（字典）。

### 6.2 类型体系

- 公共基础类型见 `src/api/common.ts`：
  - `EnableStatus = 'DISABLE' | 'ENABLE'`、`GenderType`、`PageParams { page, pageSize }`、`PageResult<T> { current, pages, records, size, total }`。
  - DTO 继承 `BaseDTO`（含 `id/creator/creatorId/createTime/modifier/modifierId/modifyTime/tenantId/ext/feature`）。
  - 保存参数继承 `BaseUpsertParams`（仅 `id?`）。
- 模块内约定：`XxxDTO extends BaseDTO`、`XxxQuery` / `XxxPageQuery extends PageParams`、`XxxUpsertParams extends BaseUpsertParams`；每个字段配 `/** 中文注释 */` 并注明枚举/后端行为（如“全量覆盖”“精确匹配”）。

### 6.3 字典（web-options）

- 模块提供 `/{domain}/web-options` 返回 `WebOptionGroup`（如 `{ statuses, genders }`）。
- 取数统一走 `cachedWebOptions(路径, loader)`：同路径全局只请求一次、失败自动移除缓存以便重试；获取函数形如 `getXxxStatusOptions()`，内部 `.then(命中 ? 后端组 : 内置兜底字典).catch(内置兜底字典)`。`loader` 内部直接 `return requestClient.post<T>(PATH)` 即可——请求层已剥离信封并返回 `data` 内业务载荷，无需再取内层字段。
- 内置兜底字典写在模块文件顶部（`xxx_OPTIONS: WebOption[]`），与后端枚举 desc 对齐；跨模块通用枚举（Enable/Gender 等）放 `common.ts` 导出。
- 页面字典选项统一转成 AntD 的 `{ label: item.name, value: item.code }`；枚举 code 是**大写业务码**，不是中文。

### 6.4 审计字段与请求体

- **新增/修改请求一律只含业务字段 + 可选 id**；严禁回传 `creator/createTime/modifier/modifyTime` 等审计字段（后端登录上下文注入）。
- 多对多关联（postCodes/roleIds/resourceIds）为**全量覆盖语义**：调用方固定携带并提交，传空数组表示“清空”。单值关联（如用户直属部门 `orgId`）为**按需覆盖语义**：有值则更新，传 null/缺省表示不更新（保持现状）。不要写“不传则保持”的假设。
- detail 接口通过开关参数控制返回载荷，如 `needRoles/needPosts/needResources`；展示需要哪些明细就传哪些。

### 6.5 参数发送约定（页面侧）

- 空字符串/空数组会触发 iam-server 参数校验失败：查询/保存前**过滤空值**，`normalize` 去首尾空格后仅拼有值字段。
- 详情展示侧的树/列表候选加载失败不阻塞主流程：`.catch(() => [])`。

### 6.6 响应信封与取数规则

- 后端（iam-server / infra-server / agent-server）所有接口统一返回信封 `{ code, msg, data }`：
  - `code` 为业务码，`0000200` 表示成功；非 `0000200` 均为错误，`msg` 为错误描述。
  - `data` 内为业务载荷（如 `PageResult<T>`、单个 DTO、`InvitationResp`、`WebOptionGroup` 等）。
- 请求层 `src/api/request.ts` 已用 `defaultResponseInterceptor`（`codeField:'code'`、`dataField:'data'`、`successCode:'0000200'`）统一处理信封：
  - 失败（`code !== 0000200`）：拦截器抛错，由 `errorMessageResponseInterceptor` 取 `msg` 统一 `message.error` 提示；业务代码一般无需自行 catch。
  - 成功：拦截器直接返回 `data` 字段内容（业务载荷）。因此 `requestClient.post<T>(...)` 的返回值就是 `T`（业务载荷），可直接使用。
- **前端取数规则（所有模块统一）**：API 函数里直接 `return requestClient.post<T>(...)`，拿到的是已剥离信封的 `data`，不要再取 `.data` / `res.data`：

  ```ts
  // 业务载荷（邀请、分页、详情、自定义结构）
  export async function inviteRegisterApi(): Promise<InvitationResp> {
    return requestClient.post<InvitationResp>('/iam/account/register/invitation', {});
  }

  // web-options 字典（loader 内同样直接返回）
  async function xxxWebOptionsApi() {
    return requestClient.post<WebOptionGroup>(PATH);
  }
  ```

  - 切勿在 `requestClient.post` 之上再包一层 `.data` 提取——信封已由请求层剥离，再取会得到 `undefined` / 错误结构。
  - 例外：SSE、WebSocket、文件 / 二进制流等数据流响应不经过该信封，按各自协议处理。
  - 确需 catch 失败分支时，只处理异常，提示已由请求层统一完成。

## 7. 近期统一约定（新增页面须遵守）

- 页面头部：列表页 `<Page>` 不带 `title/description`（避免出现冗余页头）；页面级说明文字放 `QueryCard` 的 `#tip`，不再在卡片内写独立说明行。
- 列表页布局：查询与表格**拆成两个卡片**——`#/components/list-page/QueryCard.vue`（条件 + 查询/重置/更多）+ `#/components/list-page/TableCard.vue`（`#actions` 表格左上角按钮、`#extra` 右侧信息、默认插槽放表格），见 §3.1；旧写法（单卡片内 Form + 说明行 + Table）视为待整改态。
- 详情：不用表格线框样式（Descriptions），用 §4 的分组色条 + 分隔线 + 信息块网格。
- 详情/表单均不展示 ID、租户等内部编号；系统审计字段只保留 创建人/创建时间/修改人/修改时间。
- 行内操作：`Button size="small" type="link"`，多入口时用 `Space size="small"` 平铺。
- 异步导出：一律复用 `#/components/async-export/AsyncExportButton.vue`（`submit` 传提交函数即可），文案与「去下载中心」跳转由组件统一处理，禁止页面内各自实现提示（详见 §3.1）。
- 参照文件优先级：需要新写同风格页面时，先看同模块已有实现——列表布局 `ecs/**/index.vue`、`report/**/index.vue`、`flow/**/index.vue`、`agent/**/index.vue`、`system/infra/**/index.vue`；简单列表 `mdm/org/post/index.vue`、双栏 `user/index.vue`、树表多抽屉 `role/index.vue`、详情 `role/detail.vue`、表单 `mdm/org/post/upsert.vue` 与 `user/upsert.vue`。

---

## 8. Agent 模块后端 API

agent 模块对接 agent-server。后端接口契约（OpenAPI）会频繁更新，故不在此固化，编写 agent 模块代码前请实时查看：

- OpenAPI 文档：`http://localhost:8093/v3/api-docs`（OpenAPI 3.1.0，agent-server）
- 代理前缀 `/api/agent` → `http://localhost:8093`；鉴权复用 iam 登录令牌。
- 约定：除 `GET /skill/download`、`GET /list-apps`、`GET /apps/**/threads/**` 外均为 **POST + JSON body**；分页/列表/详情/upsert/web-options 与前端 `src/api/agent/*` 一一对应。
- 前端封装位置：`apps/web-antd/src/api/agent/`（model / mcp / skill / **rag（knowledge）** 等子域）。
- **知识域（rag/knowledge）**：后端路径统一前缀 `/rag/knowledge`，知识库（/rag/knowledge）→ 知识集合（/rag/knowledge/collection）→ 知识文档（/rag/knowledge/document）三级从属，知识库另关联一个向量数据源（/rag/knowledge/data-source，目前 type 仅 `QDRANT`）。
  - 页面：`apps/web-antd/src/views/agent/rag/{knowledge, document, data-source, collection}/{index,detail,upsert}.vue`（各为独立列表页 + 详情/表单抽屉）。
  - 知识库页内嵌抽屉（复用各子域的 detail/upsert）：`views/agent/rag/components/CollectionListDrawer.vue`（查看数据集，按 `knowledgeId` 查集合）、`DocumentListDrawer.vue`（查看文档，按 `knowledgeId` / `knowledgeCollectionId` / `titleLike` / `status` 查 `/rag/knowledge/document/page`）。
  - 接口：`src/api/agent/rag/{knowledge, document, data-source, collection}.ts`，与后端 `/agent/rag/knowledge**` 一一对应（POST + JSON body，upsert 幂等、审计/operator 由后端登录上下文注入，前端不传）。
  - 数据源下可查看数据集（向量集合）：`POST /rag/knowledge/data-source/collections`（按 `code` 查集合名列表，返回 `string[]`）、`POST /rag/knowledge/data-source/collection/detail`（按 `code` + `collectionName` 查集合详情，返回固定结构 `CollectionDetail`：status / pointsCount / segmentsCount / embeddingDim / distance）。
  - 知识集合（collection）：已取消 `code` 字段，`name` 即向量库中真实 collection 名称（同一 `knowledgeDataSourceId` 下唯一），新增 `distance`（距离度量：COSINE/EUCLID/DOT/MANHATTAN）；`upsert` 新增时须传 `initCollection`（true 新建并要求 `distance` + `embeddingDim`，false 复用向量库已有集合，由后端回填距离/维度）。
  - 知识文档（document）：另含只读的「处理状态」`processingStatus`（PENDING/PROCESSING/PROCESSED/FAILED，字典取自 `web-options` 的 `processingStatuses` 组，仅展示；后端 ListReq 暂不支持按该字段过滤）；列表操作列对 `FAILED` 行提供「重新解析」，调 `POST /agent/rag/knowledge/document/reprocess`（后端同步执行解析/切片/向量化后返回最新文档）。
  - 知识文档（document）：新增/编辑表单提供「上传文档 / 输入内容」两种来源（互斥提交）——上传走通用上传组件 `src/components/uploader/BackendUploader.vue`（`/infra/oss/file/upload`，bizType=`rag-document`，未指定 OSS 桶时 `allow-no-bucket` 由后端默认处理），成功返回的 `previewUrl`/`url` 回填 `fileUrl`；输入内容则直接写 `rawContent`。
  - 字段（名称/标签/状态/向量维度/距离度量/数据源连接凭证等）以后端 OpenAPI 定义为准，编写时实时查看 §8 的 `v3/api-docs`。
  - 召回数量 topK 与相似度阈值已从「知识集合」迁移到「智能体-知识库绑定」（`knowledges[]` 子项）上，绑定时设置、该知识库下所有集合共用。

---

## 9. 流程业务域（flow）后端 API

流程域对接 flow-server（Flowable 8 引擎）。代理前缀 `/api/flow` → `http://localhost:8094`；鉴权复用 iam 登录令牌。约定与 system/iam 一致：POST + JSON body、upsert 幂等、审计字段由后端登录上下文注入、前端不传。

- 前端封装位置：`apps/web-antd/src/api/flow/`（category / form / template / **work-group** / **instance** / **instance-task**）。
- 页面位置：`apps/web-antd/src/views/flow/`：
  - `template/`：流程分类（category）、表单管理（form，含表单设计器）、工作组（group，审批人分组，同时供工单派单/认领使用）、流程定义（template，含简易流程设计器）；
  - `instance/start/`：发起流程（OA 协同办公式布局：左侧全量流程分类菜单 + 右侧已发布流程宫格，「最近使用」按当前用户最近发起的实例排序；点击流程 → 抽屉填申请标题 + 动态表单 → 提交启动 Flowable 实例）；
  - `instance/mine/`：我的申请（列表 + 详情抽屉，支持撤销）；
  - `instance/task/`：待办审批 / 已办（Tabs 切换，详情抽屉内同意 / 驳回）；
  - `instance/components/instance-detail.vue`：实例详情共享组件（两个详情抽屉共用），三个页签——**单据信息**（申请单基本信息 + 关联表单按设计器产物动态只读渲染）、**审批信息**（审批发起人信息 + 审批节点办理记录表：节点/审批人/办理结果/办理时间/审批意见）、**流程图**（按模板 `bpmnXml` 经 `parseSimpleModel` 还原节点串模型，由 `flow-diagram.vue` + 递归组件 `flow-diagram-node.vue` 只读渲染「发起人 → 节点串 → 流程结束」；旧版 BPMN 无法还原时提示并展示 XML 原文；切到该页签才懒加载 `/template/detail`）；
- 动态表单：`views/flow/instance/components/flow-form.vue` 按表单设计器产物（FormItem[]）渲染 AntD 控件，编辑模式暴露 `validate()/getValues()`，只读模式渲染信息网格；条目类型见 `FormItem.Type` 白名单，divider 跳过绑定，未知类型兜底单行文本。
- 流程实例（申请单）接口：`POST /flow/instance/{startable,start,page,list,detail,cancel,web-options}`；审批任务接口：`POST /flow/instance-task/{page,list,detail,approve,stat,web-options}`。
- 关键语义：
  - 「我的申请」传 `applicantId`（当前登录用户ID，取 `useUserStore().userInfo.userId`）；列表可传 `needTasks=true` 展示「当前审批」；
  - 「待办/已办」传 `mine=true` + `assigneeId`（当前用户），语义为 assignee = 我 **或** 公共待办（未指定审批人，任一用户可签收办理）；
  - 发起时 `formData`（按 FormItem.code 为键）同时作为流程变量，条件分支表达式可引用；
  - 实例状态 `RUNNING/APPROVED/REJECTED/CANCELLED`；任务状态 `PENDING/DONE/CANCELLED`，办理动作 `APPROVED/REJECTED`；
  - 审批人姓名后端不存储（公共待办办理时回填办理人），展示时按 assigneeId 调 `/iam/account/page`（ids）批量反查。
- 流程模板（template）设计产物为 `bpmnXml`：保存（upsert 带 bpmnXml）只落库不部署，发布走 `POST /flow/template/deploy` 回写 `flowableDefId/version`；可发起列表（`/instance/startable`）只含已启用 + 已发布 + 非「只能系统发起」的流程。
- 流程定义节点类型：审批人 / 抄送人 / 互斥条件 / 并行分支 / **延迟器**（`wflow/process/node/Delay.vue` + `config/Delay.vue`，`ProcessNodes.js` 注册 `Delay`）：延迟器支持「固定时长」（数值 + 分钟/小时/天）与「固定时间」（日期时间）两种方式，`wflow/model-adapter.ts` 映射为简易模型 `delay` 节点，`simple/compiler.ts` 编译为 BPMN 定时器中间捕获事件（`timeDuration` / `timeDate`），不产生人工任务。
- 条件分支的落库口径：结构化条件（条件组 / 组内条件 / 组间关系）随简易模型（`SimpleBranch.conditionGroups` / `conditionLogic`）base64 内嵌到 BPMN documentation，重新打开时由 `simpleToWflow` 回填条件组供可视化编辑；`SimpleBranch.expression` 只是编译产物（进 BPMN 与流程图摘要）。手工填写的「直接表达式」存 `rawExpression`，非空时优先于条件组；旧模型（只有 `expression`）按原逻辑回填到「直接表达式」。
- 延迟/异步推进的运行时补偿：定时器由 Flowable 异步执行器到点触发、不经过业务接口，flow-server 的 `InstanceRuntimeSyncJob` 每 30 秒按 id 游标轮转扫描「审批中」实例，幂等补同步待办 / 抄送，引擎实例已结束时回填终态（自动驳回 `REJECTED`，正常走完 `APPROVED`）。该任务用 `@JobWatcher`（`redis-support-lib`）调度：分布式锁保证多实例只有一个在跑，执行结果写入任务日志；因此 flow-server 依赖 Redis（本地 `spring.data.redis.password`），启动类保留 `@EnableScheduling`。
- 办理人节点（`ProcessNodes.js` 的 `Handler`）：复用审批人的全部指派规则（节点仍是 `Approval`，`props.isHandler=true`），额外配置「表单字段权限」——字段来自 `wflow/form-interface.ts` 的 `_allFormFields`，权限 `READONLY`（默认，不落库）/ `EDIT` / `REQUIRED` / `HIDDEN`；模型侧记为 `SimpleFlowNode.handler` + `formPermissions`，`simple/compiler.ts` 把权限 JSON 写入 userTask 的 `flowable:field name="formPermissions"`。运行期：`/instance-task/detail` 的待办返回 `formPermissions`，待办抽屉按权限渲染可编辑表单（隐藏不渲染、只读禁用、必填校验），同意时 `formData` 随 `/instance-task/approve` 提交，后端 `AbstractInstanceTaskProcessor#applyFormData`（由 `ApproveTaskProcessor` 调用）仅接受 EDIT/REQUIRED 字段、校验必填，合并进实例 `formData` 并写入流程变量（供后续条件分支使用）。
- 审批人规则运行期解析（设计器 `wflow/model-adapter.ts` → 后端 `WflowAssigneeExpression`）：
  - 指定人员 / 发起人自己直接写入 BPMN（`flowable:assignee` / `candidateUsers` / `${initiator}`）；
  - 部门主管 / 逐级部门主管 / 指定部门主管 / 系统角色 / 工作组编译为 UEL 表达式 `${wflowAssignee.deptLeader(execution, level, emptySkip)}`、`deptLeaders(...)`、`deptLeadersOf(execution, 'deptIds')`、`usersOfRoles(execution, 'roleIds')`、`usersOfGroups(execution, 'groupIds')`，任务创建时经契约解析：部门主管/逐级部门主管先 `lb://iam-server/account/list` 按发起人取 `orgId`（来自人员主数据），再 `lb://mdm-server/org/tree`（rootId=orgId、direction=ASCENDANT、needLeader=true）取祖先链与部门主管；指定部门主管走 `lb://mdm-server/org/list`（按 ids 查部门后取 `leaderId` 并去重），系统角色走 `lb://iam-server/role/list`（`needAccounts=true` 查角色成员后取用户 ID 并去重），工作组由 flow-server 自行维护（`/flow/work-group/**`，`flow_work_group` + `flow_work_group_member`，只取启用组）；
  - 部门主管取 `md_org.leader_id`：`level=1` 为发起人直属部门，层级按 `id_path` 拆解的祖先链向上（越界按顶级部门处理）；「未设置时跳过」= 继续向上找最近一个设置了主管的部门；逐级部门主管为「由近及远逐级收集」→ 多人生成 `candidateUsers`；系统角色 = 该角色的直接成员（不含子角色成员，不使用 Flowable `candidateGroups`）；
  - 解析失败 / 未配置时降级为空 → 任务按「公共待办」处理，不阻断流程流转；

---

## 10. 电商业务域（ecs）后端 API

电商域对接 ecs-server。代理前缀 `/api/ecs` → `http://localhost:8095`；鉴权复用 iam 登录令牌。约定与 system/iam 一致：POST + JSON body、upsert 幂等、审计字段由后端登录上下文注入、前端不传。

- 前端封装位置：`apps/web-antd/src/api/ecs/`（order / **goods-category** / **goods-brand** 等），会员已迁至 `apps/web-antd/src/api/member/`，仓储已迁至 `apps/web-antd/src/api/wms/`。
- 页面位置：`apps/web-antd/src/views/ecs/`（order / **goods** 等），会员页面见 `apps/web-antd/src/views/member/`，仓储页面见 `apps/web-antd/src/views/wms/`。
- 路由（本地开发入口，生产菜单由后端 `/mine/resource` 动态生成）：`apps/web-antd/src/router/routes/modules/ecs.ts`。会员 / 仓储静态兜底菜单分别为 `router/member-menus.ts`、`router/wms-menus.ts`；两条合并函数会剔除历史库中残留的 `/ecs/member/**`、`/ecs/wms/**` 菜单，后端未下发独立菜单时再补静态树。
- 会员权益规则 / 实例接口与菜单已归入 §12 会员中心（`/member/benefit/**`、`/member/benefit/rule/**`），不再从 ECS 域访问。
- **商品中心（gc，对接 `/ecs/goods/**`）**：分类（category）与品牌（brand）同属后端 `io.zz.ecs.goods` 包，前端对应 `api/ecs/goods-category.ts`、`api/ecs/goods-brand.ts` 与 `views/ecs/goods/{category,brand}/`：
  - 商品分类（`/ecs/goods/category/{page,list,tree,detail,upsert,web-options}`）：树形基础数据，`parentId` 指向上级（根节点不传），`idPath` 为祖先 id 链（分号包裹、含自身，如 `;1;5;`，后端维护只读）；页面为树表（`getGoodsCategoryTreeApi` 一次性全量 + 本地名称/状态过滤 + 默认全展开），行内操作平铺「详情 / 新增下级 / 修改」；新增下级的父分类通过 `presetParentId` 预设，**上级分类创建后不可修改**（同后端 `OrgServiceImpl`，编辑态上级下拉 `disabled`，后端 `upsert` 校验不一致直接报错）。
  - 品牌（`/ecs/goods/brand/{page,detail,upsert,web-options}`）：平级基础数据，`code` 唯一且创建后不可变（编辑态禁用），`firstLetter` 留空由后端取名称首字母大写；页面为简单列表（后端分页）。
  - 命名注意：`#/api` 同时聚合 flow 域，flow 已导出 `CategoryDTO` 等同名类型，故 ecs 侧类型统一加 `Goods` 前缀（`GoodsCategoryDTO` / `GoodsBrandDTO`）避免导出冲突。
- **支付中心（pay，对接 `/ecs/pay/**`）**：`api/ecs/pay-{channel,order,refund}.ts`、`views/ecs/pay/{channel,order,refund}/`：
  - 支付订单（`/ecs/pay/order/{web-options,page,list,detail,stat}`）：只读列表 + 详情抽屉；详情用 Tabs 分「订单信息」与「关联退款单」，退款单按 `payOrderId` 调 `/ecs/pay/refund/list`，退款行可再开退款单详情；详情传 `needChannel=true` 回填渠道配置（展示渠道名称）。写操作（建单/下单/查单/关单/退款）统一走 `/pay/order/process`，管理端页面暂不提供。
  - 退款单（`/ecs/pay/refund/{web-options,page,list,detail,stat}`）：只读，不提供创建/更新入口；状态 `INIT → REFUNDING → SUCCESS / FAILED`（另有 CLOSED）；页面为列表 + 详情，详情 `needPayOrder=true` 展示原支付订单。
  - 支付渠道（`/ecs/pay/channel/{web-options,page,list,detail,upsert}`）：一条记录 = 「某渠道在某支付场景下的一套参数」，商品/订单侧按 `code` 选渠道；`code` / `type` / `scene` 创建后不可修改（编辑态禁用且不提交），`terminalNo` 绑定线下收银终端。
  - `config` 为渠道私有 JSON 参数，结构由 `type` 决定；`web-options` 的 `types[].ext.fields`（`{name,type,values?}`）由后端反射参数类生成，表单据此动态渲染；中文标签/必填/密钥多行样式维护在 `PAY_CHANNEL_CONFIG_FIELD_META`（新增渠道类型时与后端参数类同步补）。
- 组织部门维护「部门主管」：`POST /mdm/org/upsert` 传 `leaderId` 设置、`null`/缺省不修改，清空用 `updateNullFields: ['leaderId']` 显式置空（后端按实体属性名转列名后单独 update，`updateById` 忽略 null 的特性不再需要「传 0 清空」约定）；`/mdm/org/list|page|detail` 传 `needLeader=true` 时由 MDM `OrgServiceImpl#assemble` 经 `AccountApi` 批量回填 `leader`（仅 id / username / nickName；展示名取 `nickName || username`）；审批人运行期解析不再有专用接口：部门主管 / 逐级部门主管由 flow 侧组合 `AccountApi#list`（取用户 `orgId`）+ `MdmOrgApi#tree`（`rootId + direction=ASCENDANT + needLeader=true`，树节点 `leader` 即部门主管）完成；「指定部门主管」走 `MdmOrgApi#list` 查部门后自行取 `leaderId` 去重；「系统角色」走 `RoleApi#list`（`needAccounts=true`）取 `RoleDTO.accounts` 后自行去重（`RoleService` 的 accounts 回填仅含本角色成员）。
- **列表页统一布局**（通用规范见 §3.1，ecs 为最早落地实现，report 域已按此改造）：`views/ecs/**/index.vue` 与 `views/report/**/index.vue` 的查询与表格拆成两个卡片，复用 `src/components/list-page/QueryCard.vue`（条件项按字段自身宽度自适应换行，默认两行，超过两行用「更多 / 收起」展开；查询、重置、更多按钮在条件区下方右对齐；查询、重置走 `search` / `reset` 事件，`#tip` 放筛选提示）与 `TableCard.vue`（`#actions` 放新增 / 批量删除等按钮，固定表格左上角；`#extra` 放已选数量等右侧信息）；下单表单页 `order/create/index.vue` 不适用。

---

## 11. 主数据业务域（mdm）后端 API

主数据域对接 mdm-server。代理前缀 `/api/mdm` → `http://localhost:8098`（网关 `/mdm/**` 剥前缀后落到服务内路径）；鉴权复用 iam 登录令牌。约定与 system/iam 一致：POST + JSON body、upsert 幂等、审计字段由后端登录上下文注入、前端不传。

- 前端封装位置：`apps/web-antd/src/api/foundation/`（通用分类 / 属性）与 `apps/web-antd/src/api/mdm/`（contract / material / unit / region / supplier）；页面位置与后端包一致：`apps/web-antd/src/views/mdm/foundation/{category,attr}/`、`views/mdm/material/{material,sku,brand,unit}/`、`views/mdm/supplier/supplier/`、`views/mdm/contract/contract/`、`views/mdm/region/`；SKU / 品牌后端包均为 `io.zz.mdm.material`，前端 API 为 `api/mdm/material-sku.ts`，品牌 API 为 `api/mdm/material-brand.ts`。生产菜单由后端 `/mine/resource` 下发，C 菜单 `path` 严格等于页面目录，`component` 由 `{path}/index` 派生，已无兼容转发页。菜单结构为「主数据 > 通用 / 物料 / 供应商」：「通用」(M, `/mdm/foundation`) 下挂「分类」「属性」两个通用页，页内以 `type = MATERIAL / SUPPLIER` 切换域，供应商分类 / 物料分类共用同一页；物料组含物料主档、计量单位，供应商组含供应商主档。`api/foundation/{category,attr}.ts` 中的 Material*/Supplier* 名称是兼容层（物料/供应商主档表单仍用于加载分类树与属性列表），底层统一调用 `/category`、`/attr`。
- 品牌主档（`/brand/{web-options,page,list,detail,upsert}`，`api/mdm/material-brand.ts`、`views/mdm/material/brand/`，菜单「主数据 > 物料 > 品牌主档」）：物料与 SKU 共用 `md_brand`，两者均有可空 `brandId`；品牌被启用的物料或 SKU 引用时服务端禁止禁用；列表/详情按 `brandId` 批量回填名称，服务端校验存在且启用，前端可置空字段含 `brandId`。
- 店铺主档（`/store/{web-options,page,list,detail,upsert}`，`api/mdm/store.ts`、`views/mdm/store/store/`，菜单「主数据 > 店铺 > 店铺维护」）：独立主表 `md_store`，`code` 租户内唯一且创建后不可变（发号场景 `MD_STORE`），`phone` 加密存储；分类复用 `md_category(type = STORE)`，联系人 / 地址 / 附件 / 变更日志复用 foundation 通用从表（`ref_type = STORE`），随 upsert 全量覆盖；更新须回传 `version`，可置空字段为 `categoryId/phone/shortName/address/remark`；ECS 已移除 merchant / merchantStore，`store_id` 就是 `md_store.id`（收银台只筛 `storeType=OFFLINE`），不作为身份或隔离维度。订单 / 支付通过 `MdmStoreApi`（`io.zz.mdm.store`）按 ID 回查门店编码与名称。
  - 类型化参数：`storeType` 为 `ONLINE/OFFLINE/VIRTUAL`，创建后不可修改；`config` JSON 按类型校验，字段元数据由后端 `web-options` 的 `storeTypes[].ext.fields` 下发（仿支付渠道范式），前端 `resolveStoreConfigFields` + `STORE_CONFIG_FIELD_META` 动态渲染并做中文映射；OFFLINE 配置收银终端号 + 省市区（RegionPicker 统一选择），ONLINE 配置平台类型，VIRTUAL 无专属参数；新增类型时后端参数类、`StoreType.configClass`、前端元信息三处需同步。
- SKU 主档（`/sku/{web-options,page,list,detail,upsert}`，`api/mdm/material-sku.ts`、`views/mdm/material/sku/`，菜单「主数据 > 物料 > SKU主档」）：独立主表 `md_sku`，通过必填 `materialId` 一对多归属物料；`code` 租户内唯一且创建后不可变（未传按 `MD_SKU` 场景发号），`barcode` 租户内可空唯一；物料须存在且启用，SKU 不重复维护计量单位（继承物料基础单位）。更新必须回传 `version`，可置空列仅 `categoryId/brandId/spec/barcode/remark`（`updateNullFields`）；列表/详情按 `materialId` 批量回填物料编码 / 名称 / 规格。`categoryId` 指向 `md_category.type=SKU`（「通用 > 分类」页自动多出 SKU 页签），`attrValues` 对应 `md_attr.type=SKU`（「通用 > 属性」页 SKU 页签），分类不绑定属性、属性全局可用；`upsert` 中 `attrValues` 为全量覆盖（不传不改、空数组清空），属性定义加载失败时前端不下发以免误清空，必填/候选项/NUMBER/DATE 校验由服务端兜底。SKU 附件复用通用 `md_attachment`（`ref_type = SKU`、`ref_id = sku_id`），随 SKU upsert 全量覆盖（不传不改、空数组清空），文件类型缺省 `IMAGE`；`needAttachments=true` 时详情/列表按 `sku_id` 批量装配，上传用 `BackendUploader`（`biz-type=sku-attachment`）。`material/detail.vue` 的「关联SKU」页签按当前物料调 `/sku/list` 展示，SKU 增减不影响物料 `version`。
- 物料主档（`/material/{web-options,page,list,detail,resolve-barcode,upsert}`，`views/mdm/material/material/`）：
  - 列表/详情：`code/name/spec/source/hazardLevel/materialType/categoryId/baseUnitCode/status`；`keyword` 同时模糊匹配 code/name/spec，`barcode` 精确反查（子表先查 materialId），`categoryId` 为精确匹配（不含下级）。
  - 详情按开关装配子表：`needBarcodes / needPrimaryBarcode / needAttrValues / needUnitConversions / needAttachments / needLogs`（日志倒序，最多 10000 条）；列表页只传 `needPrimaryBarcode`。
  - upsert 语义：更新（含仅改子表）**必须回传 `version`**（聚合乐观锁）；`barcodes / attrValues / unitConversions / attachments` 为全量覆盖（不传不改、空数组清空）；可置空列仅 `length/width/height/volume/weight/categoryId/shelfLifeDays`，清空已有值时通过 `updateNullFields` 声明实体属性名。
  - 条码 `unitCode` 必须等于基础单位或已配置换算的辅助单位；主条码每个物料最多一条；基础单位已有换算行时，须先清空换算才能改基础单位（前端提交前已做同样校验）。
  - 属性取值 `attrValue` 是业务原文：`MULTI_SELECT` 存 JSON 数组文本、`DATE` 存 `yyyy-MM-dd`、`NUMBER` 存数值文本；分类不绑定属性，所有启用的属性定义全局可用，必填写在属性定义上，前端按属性定义推导录入行（见 `views/mdm/material/material/upsert.vue` 的 `attrScope`）。
  - 前端保护：分类树/属性定义加载失败时**不下发 `attrValues`**（避免误清空已有取值）；详情加载失败时禁止提交（避免把子表当空集合清空）。
- 分类（`/category/{web-options,page,list,tree,detail,upsert}`，`views/mdm/foundation/category/`，菜单「通用 > 分类」）：物料与供应商分类共用 `md_category` 与同一页面，表格上方页签切换 `type = MATERIAL / SUPPLIER`，CRUD 全部在 foundation 的 `CategoryService`，请求体必须传 `type`；类型创建后不可改。树形基础数据，`tree` 不传 `direction` 返回全量森林、传 `rootId + direction(ASCENDANT|DESCENDANTS)` 取祖先链/子树。分类只做分类管理：不绑定扩展属性、不装配 `attrs`；`parentId` 创建后不可修改（编辑态禁用且不提交），编码创建后不可变。
- 属性（`/attr/{web-options,page,list,detail,upsert}`，`views/mdm/foundation/attr/`，菜单「通用 > 属性」）：仅物料属性（`type = MATERIAL`，创建后不可改），表格页签展示属性域；`valueType` 为 `INPUT/SELECT/MULTI_SELECT/NUMBER/DATE`，`options`（`{value,label}`）仅选项型可用且必须非空；属性全局可用不绑定分类，已有取值时禁止禁用。
- 计量单位（`/unit/{web-options,page,list,detail,upsert}`，`views/mdm/material/unit/`）：`dimension` 为 `COUNT/WEIGHT/LENGTH/VOLUME`，换算只在物料维度维护（辅助单位与基础单位量纲必须一致）；单位被物料设为基础单位或被换算行引用时禁止禁用、禁止改量纲。
- 编码均由后端发号器生成（场景 `MD_MATERIAL / MD_MATERIAL_CATEGORY / MD_UNIT / MD_MATERIAL_ATTR / MD_SUPPLIER / MD_SUPPLIER_CATEGORY`），前端新增时留空即可；分类按 type 共用 `md_category` 且发号场景各自保留，`md_attr` 仅物料属性。
- 合同主档（`/contract/{web-options,page,list,detail,upsert}`，`api/mdm/contract.ts`、`views/mdm/contract/contract/`，菜单「主数据 > 合同 > 合同主档」，ADR-0011）：甲方 `partyAOrgId` 取 `/mdm/org/list` 中 `orgType=COMPANY` 的启用组织，乙方按 `partyBType=SUPPLIER/CUSTOMER` 分别取供应商 / 客户主档 ID，甲乙双方创建后不可修改；合同类型 `contractType`（PURCHASE/SALE/SERVICE/OTHER，缺省 OTHER）与合同性质 `contractNature`（MASTER/SUPPLEMENT/FRAMEWORK/OTHER，缺省 MASTER）由 web-options 下发；`originPdfUrl` 保存签署原件扫描件，必须指向 `.pdf`，与附件分开维护。后端 `list/page/detail` 批量装配双方编码与名称。编码走发号场景 `MD_CONTRACT`，更新必须回传 `version`；附件复用 `md_attachment`（`refType=CONTRACT`）随 upsert 全量覆盖，变更日志 `needLogs=true` 时装配；可置空字段 `signDate/startDate/endDate/amount/remark/originPdfUrl` 通过 `updateNullFields` 清空，日期为 `yyyy-MM-dd` 字符串。
- 行政区划（`/region/{web-options,page,list,tree,detail,stat,upsert}`，`views/mdm/region/`；ADR-0005 从 infra 迁入）：`md_region` 按 `tenant_id` 隔离，租户可自行添加镇/街道；省/市/区县标准数据由租户初始化导入。标准区划沿用国家标准行政区划代码，租户自定义镇使用租户内唯一编码；`code` 创建后不可修改（编辑态禁用），`id` 为自增代理键且不再等于 `code`。`parentId` 指向同租户父节点，层级 `level` 为 0国家/1省/2市/3县/4乡镇（前端顶级按 1 起）。不发送变更事件，禁用父级不会自动级联禁用子级；业务侧继续冗余存 `region.code`。通用组件 `RegionPicker` 经 `#/api` 调用本域接口，ECS/ flow 表单里的省市区联动不受迁移影响。


---

## 12. 会员中心业务域（member）后端 API

会员中心从 ecs/member 拆分为独立服务 member-server（端口 8100、库 `zz_member`、应用码 009）；代理前缀 `/api/member` → `http://localhost:8100`。接口保持 POST + JSON、upsert 幂等、审计字段由后端注入。

- 前端封装：`apps/web-antd/src/api/member/`（member / member-category / member-account* / member-address / member-invoice-title / member-point-rule / member-benefit / coupon-template / coupon）；页面：`apps/web-antd/src/views/member/`（core（分类页在 `core/category/`）/ point-rule / benefit-rule / benefit（权益实例独立菜单）/ coupon-template / coupon 及账户、地址、发票抽屉）。
- 导出名与 ecs/member 完全相同，为避免顶层 barrel 重复导出，**本域页面统一 `from '#/api/member'`**，顶层 `#/api` 不 re-export `./member`；域 barrel 额外导出 common、iam account/app，满足页面里的用户 / 应用下拉依赖；门店下拉统一从 `#/api` 的 `mdm/store`（`getStoreListApi`，线下门店传 `storeType: 'OFFLINE'`）获取。
- 服务内路径：会员主档 `/member/core/**`，会员分类 `/member/category/**`，账户 `/member/account/**`，冻结 `/member/account/freeze/**`，交易 `/member/account/trans/**`，积分规则 `/member/account/point/rule/**`，地址 `/member/address/**`，发票 `/member/invoice/title/**`，权益 `/member/benefit/**`，权益规则 `/member/benefit/rule/**`，优惠券模板 `/member/coupon/template/**`，会员优惠券 `/member/coupon/**`，日志 `/member/log/**`（网关 `/member/**` 剥前缀后落到服务）。
- 会员分类（参考 mdm `foundation/category` 实现）：`member_category` 为树形基础数据（`parent_id` + `id_path`，上级创建后不可修改），接口 `/member/category/{web-options,page,list,tree,detail,upsert}`；会员主档 `member.category_id` 指向分类（精确匹配，不含下级），表单/列表/详情均按分类树反查名称；清空分类传 `updateNullFields: ['categoryId']`；存在启用会员引用或启用子分类时禁止禁用分类。
- 优惠券：模板 `/member/coupon/template/{web-options,page,list,detail,upsert,stat}` 的 `config` 按券类型（FIXED_AMOUNT / DISCOUNT）存 JSON，字段元数据由 `web-options` 的 `types[].ext.fields` 反射下发，页面按类型动态渲染（`couponConfigFieldLabel` + `COUPON_CONFIG_FIELD_HINTS` 统一中文标签/提示）；模板编码与已发放数量由后端维护。券实例 `/member/coupon/{web-options,page,list,detail,upsert,ship,use,stat}` 发放走 `/ship`（校验发行量/每人限领、来源单号幂等），核销走 `/use`（`bizNo` 幂等、`orderNo` 必填）；券码/名称/类型/配置快照发放时固化，管理端只开放状态/失效时间/摘要备注修改。
- 菜单：`iam_resource` id 167–174（会员中心 + 会员列表 / 会员分类 / 积分规则 / 权益规则 / 权益 / 优惠券模板 / 会员优惠券，已授权 ADMIN；150–166 被本地库 WMS 菜单占用）；静态兜底 `src/router/member-menus.ts` 经 `access.ts` 的 `mergeMemberMenus` 合并，后端下发 `/member` 后以后端为准。
- **权益实例独立菜单**（`/member/benefit`，`iam_resource` id 174）：`views/member/benefit/{index,detail,upsert}.vue` 为全量权益列表（可跨会员查询），发放时通过 `MemberSelect` 选会员 + 启用规则下拉，核销支持按行 ID 或手输权益编码（`bizNo` 幂等）；`member/core/detail.vue` 的「会员数据 > 权益」Tab 保留，仅用于按会员查看。详情接口 `getMemberBenefitDetailApi(id, needRule, needLogs)` 默认装配关联规则与变更日志，修改表单仅开放状态 / 次数 / 失效时间 / 摘要备注。

---

## 13. 社交业务域（sns）后端 API

社交域对接 sns-server（端口 8101、库 `zz_sns`、应用码 010），代理前缀 `/api/sns` → `http://localhost:8101`，网关路由 `/sns/**`（见 ADR-0015）。

- 前端骨架：`apps/web-antd/src/api/sns/index.ts`（顶层 `#/api` 已 re-export）、`src/router/routes/modules/sns.ts`（暂无脱离后端菜单的静态路由）、`src/router/sns-menus.ts`（静态菜单 + `mergeSnsMenus`，已接入 `access.ts`）。
- 账号管理（`/sns/account`，后端 `io.zz.sns.external`）：`api/sns/account.ts`、`views/sns/account/{index,detail,upsert}.vue`，菜单「社交中心 > 账号管理」（后端下发 `/sns` 后以后端为准，生产环境仍需在 `iam_resource` 补权限记录与 ADMIN 授权）。
  - 接口 `/sns/account/{web-options,page,list,detail,upsert}`：POST + JSON、upsert 幂等；`platform / accountType / platformAccountId` 是租户内唯一身份且创建后不可修改。
  - `appSecret` 加密存储、对外打码；编辑表单留空表示沿用原凭证，不回传打码值。
  - `config` 按 `accountType` 变化：`web-options` 的 `accountTypes[].ext.fields` 由后端反射配置类生成，前端用 `resolveSnsAccountConfigFields` 合并中文标签动态渲染；敏感值不得放 `config`。
- 私信管理（`/sns/message`，后端 `io.zz.sns.external`）：`api/sns/message.ts`、`views/sns/message/index.vue`（左侧会话列表 + 右侧对话/回复）。接口 `/sns/conversation/{page,list,detail,read}`、`/sns/message/{page,list,detail,reply,sync}`；消息 append-only，无手工 upsert。微信没有主动拉取粉丝消息的开放接口，收信走公众号 XML 事件回调（`WechatCallbackController`），回复走 `/cgi-bin/message/custom/send` 且仅支持文本；`/message/sync` 为未来支持主动拉取的平台预留，微信调用返回明确参数错误。消息表无 `tenant_id`，消息查询必须传 `conversationId` 由后端校验归属；未读由会话 `lastReadMessageId` 推导，打开会话即调 `/conversation/read`。
- 分析快照（`/sns/analysis`，后端 `io.zz.sns.external`）：`api/sns/analysis.ts`、`views/sns/analysis/{index,detail}.vue`，菜单「社交中心 > 分析快照」（`iam_resource` id 183，父 179，已授权 ADMIN）。接口 `/sns/analysis/{web-options,page,list,detail,latest,sync}`；快照 append-only，同一统计日可多次采集，不提供手工 upsert。`metrics` 按 `metricType` 存平台原始指标，键口径见 `SNS_ANALYSIS_METRIC_KEY_LABELS`（与后端 `AnalysisSnapshot.MetricKey` 对齐）。`/analysis/sync` 需传 `accountId + metricType`，日期留空默认同步昨天（平台 T+1），单次最多 7 天；微信通过 datacube 接口拉取用户增减 / 累计用户 / 图文 / 消息数据，未接入的平台由适配器默认拒绝。`latest` 每种指标类型返回最新一条快照，供概览取数；趋势图走 `/analysis/page` 并按 `statDate__ASC` 排序。
- 文章管理（`/sns/article`，后端 `io.zz.sns.external`）：`api/sns/article.ts`、`views/sns/article/{index,detail,upsert}.vue`，菜单「社交中心 > 文章管理」。接口 `/sns/article/{web-options,page,list,detail,upsert,publish}`；草稿 CRUD 的 `platform` 由所属账号推导，身份字段 `accountId` 创建后不可修改，`platformArticleId / status / publishTime / publishError` 由发布流程维护、upsert 不接受。仅 `DRAFT / PUBLISH_FAILED` 可编辑与发布；`/publish` 失败返回 `PUBLISH_FAILED` + 脱敏 `publishError`（不抛异常），前端据此提示并支持重试。`ext` 放平台差异字段：微信 `thumb_media_id`（永久封面素材，发布必填）/ `digest`，小红书 `images` / `topics`；微信走草稿箱 + 免费发布适配，其它平台由适配器默认拒绝。清空 `ext` 传 `updateNullFields: ['ext']`。
- 内部 IM（`/sns/im/**`，前端 `api/sns/im.ts` + `views/sns/im/`）：消息 append-only，发送仍走 `/message/upsert`。新增能力：`POST /im/message/forward`（`messageIds` 支持单条 / 多条，服务端逐条重发到 `targetConversationId`，content 带 `forwardFrom` 来源标记）、`/message/upsert` 可选 `quoteMessageId`（服务端生成同会话引用快照到 `sns_im_message.quote`，前端消息 DTO 读 `quote`）、`/im/favorite/{list,toggle}`（按账号隔离的收藏快照，取消收藏置 DISABLE）、`GET /im/file/download?messageId=xxx`（按消息鉴权后回传字节流，前端 `downloadImFileApi` 触发浏览器保存）。对应表：`sns_im_message.quote` 列与 `sns_im_favorite` 表，DDL 与存量迁移语句见 `io-zz-be/zz-server-sns/server/src/test/resources/mysql/sns.sql`。消息操作一律通过右键菜单（`ChatMessageItem` 抛 `contextmenu`，`index.vue` 的 `Teleport` 浮层统一处理复制/多选/撤回/引用/转发/收藏/置顶/下载/删除），不在消息行内放常驻操作按钮；置顶另用 `POST /im/message/pin/{list,toggle}` 与 `sns_im_message_pin` 表（按账号隔离）。
- 后续新增页面时：在 `src/api/sns/` 按域补接口类型与函数，在 `views/sns/<模块>/` 落 `{index,detail,upsert}.vue`，在 `sns-menus.ts` 登记菜单，并在 `iam_resource` 补权限记录与 ADMIN 授权。
