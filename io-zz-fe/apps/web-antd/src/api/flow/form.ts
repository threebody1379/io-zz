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
 * - upsert 幂等：带 id 更新，不带 id 新增；设计器 rule 结构化存入 items，全局配置（option）存入 form.props
 * - 新增/编辑不传任何审计字段（创建人/时间、修改人/时间等），由后端从登录上下文注入
 */

/** web-options 缓存路径 */
const FORM_OPTIONS_PATH = '/flow/form/web-options';

/** 表单状态（对应后端 Form.Status） */
export type FormStatus = 'DRAFT' | 'ENABLED' | 'DISABLED';

/** FormItem 类型（对应后端 FormItem.type，存储设计器原始类型字符串，如 input/select） */
export type FormItemType = string;

/** 表单输入项（对应后端 FormItem） */
export interface FormItem {
  /** 条目编码（表单内唯一，对应设计器 rule.field） */
  code?: string;
  /** 条目名称/标签（对应设计器 rule.title） */
  name?: string;
  /** 条目类型（FormItem.Type） */
  type?: FormItemType;
  /** 显示排序（升序） */
  sort?: number;
  /** 额外属性：组件 props（含 placeholder 等）、默认值 value、校验 validate、选项 options 等（对应后端 FormItem.props，json） */
  props?: null | Record<string, unknown>;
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
  /** 表单输入项列表（对应后端 FormItem） */
  items?: FormItem[];
  /** 表单额外属性/全局配置（对应后端 Form.props，设计器 option） */
  props?: null | Record<string, unknown>;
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

/** 表单列表查询参数（POST /form/list，对应后端 ListReq） */
export interface FormListQuery {
  /** 表单 ID 集合（IN 查询） */
  ids?: number[];
  /** 表单编码（精确匹配） */
  code?: string;
  /** 表单名称（模糊匹配） */
  nameLike?: string;
  /** 状态（Form.Status） */
  status?: FormStatus;
  /** 查询行数上限（后端默认 200） */
  limitSize?: number;
}

/**
 * 表单新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）。
 * 表单输入项通过 items 透传（设计器 rule 结构化转换），表单全局配置通过 props 透传（设计器 option）。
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
  /** 表单输入项（由设计器 rule 结构化转换而来，对应后端 FormItem） */
  items?: FormItem[];
  /** 表单额外属性/全局配置（由设计器 option 透传，对应后端 Form.props） */
  props?: null | Record<string, unknown>;
}

/**
 * 类型映射已移除：后端 FormItem.type 直接存储设计器原始类型字符串（如 input/select），
 * 前端透传即可无损还原，无需枚举与映射表。允许的 type 集合由后端 FormItem.Type 白名单约束。
 */

/**
 * 将单个 FcDesigner rule 转换为 FormItem（仅含 field 的真实表单项）
 * @param rule FcDesigner 的 rule 元素
 * @param index 在 rule 数组中的序号，作为 sort
 */
export function ruleToFormItem(
  rule: Record<string, any>,
  index: number,
): FormItem {
  const ruleProps = (rule.props ?? {}) as Record<string, any>;
  // 额外属性汇总：组件 props + 默认值 value + 校验 validate（原 feature 位已废弃）
  const props: Record<string, any> = { ...ruleProps };
  if (rule.value !== undefined) {
    props.value = rule.value;
  }
  if (Array.isArray(rule.validate) && rule.validate.length > 0) {
    props.validate = rule.validate;
  }
  if (Array.isArray(rule.options) && rule.options.length > 0) {
    props.options = rule.options;
  }
  return {
    code: rule.field,
    name: rule.title,
    // 直接透传设计器原始类型，保证无损还原
    type: rule.type,
    sort: index,
    // 额外属性原样持久化（含组件 props（placeholder/style/multiple 等）/ value / validate / options），类型保真
    props: Object.keys(props).length ? props : null,
  };
}

/**
 * 将 FormItem 还原为 FcDesigner rule（用于详情/预览渲染）
 * @description 与 {@link ruleToFormItem} 互逆，无法完整还原设计器专有 props，仅还原核心字段
 */
export function formItemToRule(item: FormItem): Record<string, any> {
  const { value, validate, options, ...attrs } = (item.props ?? {}) as Record<
    string,
    any
  >;
  return {
    type: item.type,
    field: item.code,
    name: item.code,
    title: item.name,
    // value 从 props 还原（原 rule 顶层默认值），类型保真
    value,
    // 其余额外属性还原为组件 props（placeholder/required/disabled/hidden/style 等原样回填）
    props: { ...attrs },
    ...(Array.isArray(validate) ? { validate } : {}),
    options: Array.isArray(options) ? options : undefined,
  };
}

/**
 * 表单字典（web-options）
 * @description POST /form/web-options，返回 { statuses, features, fieldTypes }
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
 * 表单列表
 * @description POST /form/list：传 ids 按ID集合查询（流程定义关联表单下拉/名称反查用）
 */
export async function getFormListApi(params?: FormListQuery) {
  return requestClient.post<FormDTO[]>('/flow/form/list', params ?? {});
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
