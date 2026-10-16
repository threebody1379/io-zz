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
 * 流程表单（Form）模块接口
 * @description 对接 flow-server /form/**：
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 * - code 精确匹配、name 模糊匹配、status 为 Form.Status（DRAFT/ENABLED/DISABLED）
 * - upsert 幂等：带 id 更新，不带 id 新增；表单的视觉设计（FcDesigner 规则）存放在 ext.design 中
 * - 新增/编辑不传任何审计字段（创建人/时间、修改人/时间等），由后端从登录上下文注入
 */

/** web-options 缓存路径 */
const FORM_OPTIONS_PATH = '/flow/form/web-options';

/** 表单状态（对应后端 Form.Status） */
export type FormStatus = 'DRAFT' | 'ENABLED' | 'DISABLED';

/** FcDesigner 导出的表单设计（规则 + 全局配置），整体存入 Form.ext.design */
export interface FormDesign {
  /** 表单项规则（FcDesigner.getRule() 返回值） */
  rule: unknown[];
  /** 表单全局配置（FcDesigner.getOption() 返回值） */
  option: Record<string, unknown>;
}

/** 表单实体 */
export interface FormDTO extends BaseDTO {
  /** 表单编码（租户内唯一，新增可留空由后端生成） */
  code?: string;
  /** 表单名称 */
  name?: string;
  /** 表单说明 */
  description?: string;
  /** 版本号（每次更新自增） */
  version?: number;
  /** 状态（Form.Status） */
  status?: FormStatus;
}

/** 表单分页查询参数 */
export interface FormPageQuery extends PageParams {
  /** 表单编码（精确匹配） */
  code?: string;
  /** 表单名称（模糊匹配） */
  name?: string;
  /** 状态（Form.Status） */
  status?: FormStatus;
}

/**
 * 表单新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * 表单视觉设计通过 ext.design 透传（FcDesigner 的 rule/option 整体）。
 */
export interface FormUpsertParams extends BaseUpsertParams {
  /** 表单编码（新增可留空由后端生成；编辑时禁用，创建后不可修改） */
  code?: string;
  /** 表单名称（必填） */
  name: string;
  /** 表单说明 */
  description?: string;
  /** 状态（Form.Status） */
  status: FormStatus;
  /** 扩展信息，设计器产物统一放在 ext.design = { rule, option } */
  ext?: null | Record<string, unknown>;
}

/**
 * 表单字典（web-options）
 * @description POST /form/web-options，返回 { statuses, features, fieldTypes, fieldFeatures }
 */
async function formWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(FORM_OPTIONS_PATH);
}

/**
 * 分页查询表单
 * @description POST /form/page
 */
export async function getFormPageApi(params: FormPageQuery) {
  return requestClient.post<PageResult<FormDTO>>('/flow/form/page', params);
}

/**
 * 表单详情
 * @description POST /form/detail
 */
export async function getFormDetailApi(id: number) {
  return requestClient.post<FormDTO>('/flow/form/detail', { id });
}

/**
 * 新增/修改表单（幂等 upsert）
 * @description POST /form/upsert：带 id 更新，不带 id 新增；
 * 请求体仅含业务字段 + ext（设计器产物），审计字段由后端注入
 */
export async function upsertFormApi(params: FormUpsertParams) {
  return requestClient.post<{ form: FormDTO }>('/flow/form/upsert', params);
}

/**
 * 表单状态下拉选项
 * @description 优先取 /form/web-options（已缓存），不可用则用内置兜底字典
 */
export function getFormStatusOptions(): Promise<WebOption[]> {
  const FORM_STATUS_OPTIONS: WebOption[] = [
    { code: 'DRAFT', name: '草稿' },
    { code: 'ENABLED', name: '启用' },
    { code: 'DISABLED', name: '停用' },
  ];
  return cachedWebOptions(FORM_OPTIONS_PATH, formWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : FORM_STATUS_OPTIONS,
    )
    .catch(() => FORM_STATUS_OPTIONS);
}
