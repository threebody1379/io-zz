import type {
  BaseDTO,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
  WebOptionGroup,
} from '../../common';

import type { SkillToolDTO } from './skill-tool';

import { cachedWebOptions, ENABLE_STATUS_OPTIONS } from '../../common';

import { requestClient } from '#/api/request';

/**
 * 用户技能（Agent Skill）模块接口
 * @description 对接 agent-server /skill/**（代理前缀 /api/agent → agent-server）：
 * - 技能是用户上传/登记的能力包，元数据含 code（租户内唯一）/ name / description / status，
 *   资源落地在 upload-dir/{tenantId}/{uuid}，uri 记录相对路径（上传自动生成，手动维护可留空）
 * - 技能上下文 context：对象数组，含 key / description / required / value，用于设置技能运行的上下文参数；
 *   仅 /skill/upsert 接收该字段，/skill/upload 的表单字段（UploadReq）**不含** context，
 *   故上传后如需写入 context，需再调用 upsert
 * - 标准查询接口 page / list / detail / upsert / web-options 与 provider 等模块一致（POST + JSON body）
 * - 上传 /skill/upload（multipart）：传压缩包（zip / tar / tar.gz / tgz 等），解压校验后落库并生成 uri；
 *   复用 id 时按“重新上传”更新该技能的资源包
 * - 下载 /skill/download（GET，返回 zip 流）：按 id 实时压缩落地目录
 */

/** 技能上下文参数项（对应后端 Skill.Context） */
export interface SkillContextItem {
  /** 参数名（key） */
  key?: string;
  /** 参数说明 */
  description?: string;
  /** 是否必填 */
  required?: boolean;
  /** 参数值 */
  value?: string;
}

/** 技能 DTO */
export interface SkillDTO extends BaseDTO {
  /** 技能编码（租户内唯一，新增不传则后端随机生成） */
  code?: string;
  /** 技能名称 */
  name?: string;
  /** 技能描述 */
  description?: string;
  /** 资源地址：上传后的相对落地路径（前端不直接展示，编辑时不修改） */
  uri?: string;
  /** 文件名：上传时记录，用于展示（前端不直接展示资源地址，改用文件名） */
  filename?: string;
  /** 启用状态 */
  status?: EnableStatus;
  /** 技能上下文参数 */
  context?: SkillContextItem[];
  /** 已绑定工具列表（详情/列表携带 needTools 时装配） */
  tools?: SkillToolDTO[];
}

/** 技能分页查询条件 */
export interface SkillPageQuery extends PageParams {
  /** 技能编码（精确） */
  code?: string;
  /** 技能名称（模糊匹配，nameLike） */
  nameLike?: string;
  /** 启用状态（精确） */
  status?: EnableStatus;
}

/**
 * 手动新增/修改技能（可不关联资源包）
 * @description 支持局部提交：仅解除工具绑定（或仅改 context）时，只需 id + 相应字段；
 * name / status 仅新增（无 id）时必填，故此处设为可选。
 */
export interface SkillUpsertParams {
  /** 编辑时传 ID，新增不传 */
  id?: number;
  /** 技能名称（新增时必填） */
  name?: string;
  /** 技能描述 */
  description?: string;
  /** 启用状态（新增时必填） */
  status?: EnableStatus;
  /** 技能上下文参数（全量覆盖：传空数组表示清空） */
  context?: SkillContextItem[];
  /** 待解除的工具关联 id（skill_tool.id），传入即删除对应子表记录 */
  disableTools?: number[];
}

/** 上传技能压缩包（创建或更新资源包） */
export interface SkillUploadParams {
  /** 更新资源包时传技能 ID，新增不传 */
  id?: number;
  /** 技能编码（新增不传则自动生成） */
  code?: string;
  /** 技能名称（必填） */
  name: string;
  /** 技能描述 */
  description?: string;
  /** 启用状态（不传则新增默认启用） */
  status?: EnableStatus;
  /** 压缩包文件（zip / tar / tar.gz / tgz 等） */
  file: Blob | File;
}

/**
 * 归一化技能上下文参数
 * @description 去首尾空格、统一 required 布尔值，并剔除未填写参数名（key）的空项
 */
export function normalizeSkillContext(items?: SkillContextItem[]): SkillContextItem[] {
  return (items ?? [])
    .map((item) => ({
      key: item.key?.trim() || undefined,
      description: item.description?.trim() || undefined,
      required: item.required ?? false,
      value: item.value?.trim() || undefined,
    }))
    .filter((item) => !!item.key);
}

const SKILL_WEB_OPTIONS_PATH = '/agent/skill/web-options';

/** 分页查询技能 */
export async function getSkillPageApi(params: SkillPageQuery) {
  return requestClient.post<PageResult<SkillDTO>>('/agent/skill/page', params);
}

/** 列表（不分页） */
export async function getSkillListApi(params?: SkillPageQuery) {
  return requestClient.post<SkillDTO[]>('/agent/skill/list', params ?? {});
}

/** 详情（needTools 为 true 时同时装配已绑定工具列表 SkillDTO.tools） */
export async function getSkillDetailApi(id: number, needTools = false) {
  return requestClient.post<SkillDTO>('/agent/skill/detail', {
    id,
    ...(needTools ? { needTools: true } : {}),
  });
}

/** 手动新增/修改（幂等 upsert） */
export async function upsertSkillApi(params: SkillUpsertParams) {
  return requestClient.post<{ skill: SkillDTO }>('/agent/skill/upsert', params);
}

/** 上传压缩包创建/更新技能（multipart/form-data） */
export async function uploadSkillApi(params: SkillUploadParams) {
  return requestClient.upload<{ skill: SkillDTO }>('/agent/skill/upload', { ...params });
}

/**
 * 下载技能资源（zip 流）
 * @description GET /agent/skill/download?id=xxx；从响应的 Content-Disposition 解析文件名，
 * 触发浏览器下载。仅当技能存在资源（uri 非空）时可成功。
 */
export async function downloadSkillApi(id: number) {
  const resp = (await requestClient.download<Blob>('/agent/skill/download', {
    params: { id },
    responseReturn: 'raw',
  })) as unknown as {
    data: Blob;
    headers: Record<string, string>;
  };
  const blob = resp.data;
  const cd = resp.headers?.['content-disposition'] ?? '';
  const match =
    cd.match(/filename\*=UTF-8''([^;]+)/i) ?? cd.match(/filename="?([^";]+)"?/i);
  const rawName = match?.[1];
  const fileName = rawName ? decodeURIComponent(rawName) : `skill-${id}.zip`;
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}

/** web-options 加载（statuses 组） */
function getSkillWebOptionsApi(): Promise<WebOptionGroup> {
  return requestClient.post<WebOptionGroup>(SKILL_WEB_OPTIONS_PATH, {});
}

/** 状态选项（web-options statuses，失败用通用启用/禁用字典兜底） */
export function getSkillWebOptions(): Promise<WebOption[]> {
  return cachedWebOptions(SKILL_WEB_OPTIONS_PATH, getSkillWebOptionsApi)
    .then((group) => (group.statuses?.length ? group.statuses : ENABLE_STATUS_OPTIONS))
    .catch(() => ENABLE_STATUS_OPTIONS);
}
