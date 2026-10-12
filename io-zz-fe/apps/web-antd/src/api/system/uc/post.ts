import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import { requestClient } from '#/api/request';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

/**
 * 岗位（Post）模块接口
 * @description 对接 uc-server /post/**：
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 * - code 精确匹配、name 模糊匹配、status 为 EnableEnum
 * - upsert 幂等：带 id 更新，不带 id 新增
 * - 新增/编辑不传任何审计字段（创建人/时间、修改人/时间、WebOperator 等），
 *   由后端从登录上下文注入，详见 common.ts 的审计字段规范
 */

/** web-options 缓存路径 */
const POST_OPTIONS_PATH = '/uc/post/web-options';

/** 岗位实体 */
export interface PostDTO extends BaseDTO {
  /** 岗位编码 */
  code: string;
  /** 岗位名称 */
  name: string;
  /** 排序优先级 */
  priority?: number;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/** 岗位分页查询参数 */
export interface PostPageQuery extends PageParams {
  /** 岗位编码（精确匹配） */
  code?: string;
  /** 岗位名称（模糊匹配） */
  name?: string;
  /** 状态（EnableEnum） */
  status?: EnableStatus;
}

/**
 * 岗位新增/修改参数
 * @description 仅业务字段 + 可选 id；审计字段一律不传（由后端注入）
 */
export interface PostUpsertParams extends BaseUpsertParams {
  /** 岗位编码（新增/修改均必填） */
  code: string;
  /** 岗位名称 */
  name: string;
  /** 排序优先级 */
  priority?: number;
  /** 状态（EnableEnum） */
  status: EnableStatus;
}

/**
 * 岗位字典（web-options）
 * @description POST /post/web-options，返回 { statuses: [...] }
 */
async function postWebOptionsApi() {
  return requestClient.post<WebOptionGroup>(POST_OPTIONS_PATH);
}

/**
 * 分页查询岗位
 * @description POST /post/page
 */
export async function getPostPageApi(params: PostPageQuery) {
  return requestClient.post<PageResult<PostDTO>>('/uc/post/page', params);
}

/**
 * 岗位详情
 * @description POST /post/detail
 */
export async function getPostDetailApi(id: number) {
  return requestClient.post<PostDTO>('/uc/post/detail', { id });
}

/**
 * 新增/修改岗位（幂等 upsert）
 * @description POST /post/upsert：带 id 更新，不带 id 新增；
 * 请求体仅含业务字段，审计字段由后端注入
 */
export async function upsertPostApi(params: PostUpsertParams) {
  return requestClient.post<{ post: PostDTO }>('/uc/post/upsert', params);
}

/**
 * 岗位状态下拉选项
 * @description 优先取 /post/web-options（已缓存，同一路径全局仅请求一次）；
 * 接口不可用或未返回时，使用 EnableEnum 内置字典兜底，保证页面始终有状态可渲染
 */
export function getPostStatusOptions(): Promise<WebOption[]> {
  return cachedWebOptions(POST_OPTIONS_PATH, postWebOptionsApi)
    .then((groups) =>
      groups.statuses?.length ? groups.statuses : ENABLE_STATUS_OPTIONS,
    )
    .catch(() => ENABLE_STATUS_OPTIONS);
}
