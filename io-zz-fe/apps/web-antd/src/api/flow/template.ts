import type {
  BaseDTO,
  BaseUpsertParams,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions } from '../common';

/**
 * 审批流程定义（Template）模块接口
 * @description 对接 flow-server /template/**：
 * - 模板为扁平单表（非树形）：归属某个流程分类（categoryId 必填），可关联表单（formId 可选）
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 * - code 精确匹配、nameLike 模糊匹配、status 为 Template.Status（DRAFT/ENABLED/DISABLED）
 * - upsert 幂等：带 id 更新，不带 id 新增；code 不传由后端生成且创建后不可变
 * - flowableDefId 由流程部署后回写、version 随流程定义发布递增，均不通过 upsert 传入
 * - 新增/编辑不传任何审计字段（创建人/时间、修改人/时间等），由后端从登录上下文注入
 */

/** web-options 缓存路径 */
const TEMPLATE_OPTIONS_PATH = '/flow/template/web-options';

/** 流程状态（对应后端 Template.Status） */
export type TemplateStatus = 'DISABLED' | 'DRAFT' | 'ENABLED';

/** 可发起的数据范围（对应后端 Template.StartScopeEnum） */
export type StartScope =
  | 'ALL'
  | 'CUSTOM_ORG'
  | 'CUSTOM_USER'
  | 'ORG'
  | 'ORG_AND_CHILD'
  | 'SELF';

/** 流程特性位（对应后端 Template.Feature） */
export type TemplateFeature = 'SYSTEM_ONLY';

/** 流程实体 */
export interface TemplateDTO extends BaseDTO {
  /** 所属流程分类ID（必填） */
  categoryId?: number;
  /** 流程编码（租户内唯一，新增可留空由后端生成） */
  code?: string;
  /** 自定义数据范围ID列表（startScope 为 CUSTOM_ORG 时为组织ID，CUSTOM_USER 时为用户ID） */
  dataScopeIds?: number[];
  /** 流程说明 */
  description?: string;
  /** Flowable 流程定义ID（部署后由后端回写，前端不可编辑） */
  flowableDefId?: null | string;
  /** 关联表单ID（可选） */
  formId?: null | number;
  /** 图标 */
  icon?: string;
  /** 流程名称 */
  name?: string;
  /** 流程管理员ID */
  ownerPersonId?: null | number;
  /** 流程管理员姓名 */
  ownerPersonName?: null | string;
  /** BPMN 2.0 流程定义 XML（流程设计器产物，部署时以此为源） */
  bpmnXml?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 可发起的数据范围 */
  startScope?: StartScope;
  /** 状态（Template.Status） */
  status?: TemplateStatus;
  /** 版本号（随流程定义发布递增） */
  version?: number;
  /** 已启用的特性位集合（后端由 feature 值反推） */
  features?: TemplateFeature[];
}

/** 流程查询参数（后端 ListReq） */
export interface TemplateQuery {
  /** 流程 ID */
  id?: number;
  /** 流程 ID 集合（IN 查询） */
  ids?: number[];
  /** 所属流程分类ID */
  categoryId?: number;
  /** 关联表单ID */
  formId?: number;
  /** 流程编码（精确匹配） */
  code?: string;
  /** 流程名称（模糊匹配） */
  nameLike?: string;
  /** 状态（Template.Status） */
  status?: TemplateStatus;
  /** 可发起的数据范围 */
  startScope?: StartScope;
  /** 流程管理员ID */
  ownerPersonId?: number;
  /** 查询行数上限（后端默认 200） */
  limitSize?: number;
}

/** 流程分页查询参数 */
export interface TemplatePageQuery extends PageParams {
  /** 所属流程分类ID */
  categoryId?: number;
  /** 流程编码（精确匹配） */
  code?: string;
  /** 流程名称（模糊匹配） */
  nameLike?: string;
  /** 状态（Template.Status） */
  status?: TemplateStatus;
  /** 可发起的数据范围 */
  startScope?: StartScope;
}

/**
 * 流程新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * 特性位按全量替换语义提交：enabledFeatures 为勾选集合、disabledFeatures 为未勾选集合。
 */
export interface TemplateUpsertParams extends BaseUpsertParams {
  /** 所属流程分类ID（必填） */
  categoryId: number;
  /** 流程编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 自定义数据范围ID列表（startScope 为 CUSTOM_ORG/CUSTOM_USER 时必填，其余范围不传） */
  dataScopeIds?: number[];
  /** 流程说明 */
  description?: string;
  /** 本次置位的特性位（勾选集合） */
  enabledFeatures?: TemplateFeature[];
  /** 本次清除的特性位（未勾选集合） */
  disabledFeatures?: TemplateFeature[];
  /** 关联表单ID（可选） */
  formId?: number;
  /** 图标 */
  icon?: string;
  /** 流程名称（必填） */
  name: string;
  /** 流程管理员ID */
  ownerPersonId?: number;
  /** 流程管理员姓名 */
  ownerPersonName?: string;
  /** BPMN 2.0 流程定义 XML（流程设计器保存时传入） */
  bpmnXml?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 可发起的数据范围 */
  startScope?: StartScope;
  /** 状态（Template.Status） */
  status?: TemplateStatus;
}

/**
 * 流程字典（web-options）
 * @description POST /template/web-options，返回 { statuses, startScopes, features }
 */
async function templateWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(TEMPLATE_OPTIONS_PATH);
}

/**
 * 分页查询流程
 * @description POST /template/page
 */
export async function getTemplatePageApi(params: TemplatePageQuery) {
  return requestClient.post<PageResult<TemplateDTO>>(
    '/flow/template/page',
    params,
  );
}

/**
 * 流程列表
 * @description POST /template/list
 */
export async function getTemplateListApi(params?: TemplateQuery) {
  return requestClient.post<TemplateDTO[]>('/flow/template/list', params ?? {});
}

/**
 * 流程详情
 * @description POST /template/detail
 */
export async function getTemplateDetailApi(id: number) {
  return requestClient.post<TemplateDTO>('/flow/template/detail', { id });
}

/**
 * 新增/修改流程（幂等 upsert）
 * @description POST /template/upsert：带 id 更新，不带 id 新增；
 * 请求体仅含业务字段，审计字段由后端注入。
 * 带 bpmnXml 时仅保存设计，不会部署到 Flowable（发布请调用 deployTemplateApi）。
 */
export async function upsertTemplateApi(params: TemplateUpsertParams) {
  return requestClient.post<{ template: TemplateDTO }>(
    '/flow/template/upsert',
    params,
  );
}

/**
 * 发布流程定义到 Flowable
 * @description POST /template/deploy：部署模板当前 bpmnXml，回写 flowableDefId（流程定义ID），
 * version 同步为流程定义版本（同一编码重复发布递增）
 */
export async function deployTemplateApi(id: number) {
  return requestClient.post<{ template: TemplateDTO }>(
    '/flow/template/deploy',
    { id },
  );
}

/** 流程状态内置兜底字典 */
const TEMPLATE_STATUS_OPTIONS: WebOption[] = [
  { code: 'DRAFT', name: '草稿' },
  { code: 'ENABLED', name: '启用' },
  { code: 'DISABLED', name: '停用' },
];

/** 可发起数据范围内置兜底字典 */
const START_SCOPE_OPTIONS: WebOption[] = [
  { code: 'ALL', name: '所有数据' },
  { code: 'ORG', name: '本部门数据' },
  { code: 'ORG_AND_CHILD', name: '本部门及子部门数据' },
  { code: 'CUSTOM_ORG', name: '自定义组织' },
  { code: 'CUSTOM_USER', name: '自定义用户' },
  { code: 'SELF', name: '仅本人数据' },
];

/** 流程特性内置兜底字典 */
const TEMPLATE_FEATURE_OPTIONS: WebOption[] = [
  { code: 'SYSTEM_ONLY', name: '只能系统发起' },
];

/**
 * 流程状态下拉选项
 * @description 优先取 /template/web-options（已缓存），不可用则用内置兜底字典
 */
export function getTemplateStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(TEMPLATE_OPTIONS_PATH, templateWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : TEMPLATE_STATUS_OPTIONS,
    )
    .catch(() => TEMPLATE_STATUS_OPTIONS);
}

/**
 * 可发起数据范围下拉选项
 * @description 优先取 /template/web-options（已缓存），不可用则用内置兜底字典
 */
export function getStartScopeOptions(): Promise<WebOption[]> {
  return cachedWebOptions(TEMPLATE_OPTIONS_PATH, templateWebOptionsApi)
    .then((groups) =>
      groups.startScopes?.length ? groups.startScopes : START_SCOPE_OPTIONS,
    )
    .catch(() => START_SCOPE_OPTIONS);
}

/**
 * 流程特性下拉选项
 * @description 优先取 /template/web-options（已缓存），不可用则用内置兜底字典
 */
export function getTemplateFeatureOptions(): Promise<WebOption[]> {
  return cachedWebOptions(TEMPLATE_OPTIONS_PATH, templateWebOptionsApi)
    .then((groups) =>
      groups.features?.length ? groups.features : TEMPLATE_FEATURE_OPTIONS,
    )
    .catch(() => TEMPLATE_FEATURE_OPTIONS);
}

/**
 * 是否为自定义数据范围（需要选择 dataScopeIds）
 * @description CUSTOM_ORG 对应组织ID、CUSTOM_USER 对应用户ID
 */
export function isCustomStartScope(scope?: StartScope): boolean {
  return scope === 'CUSTOM_ORG' || scope === 'CUSTOM_USER';
}
