import type { WebOption } from './common';
import type { DictValueDTO } from './system/infra/dict-value';

import { requestClient } from '#/api/request';

import { APP_CODE } from './auth';

/**
 * 应用前端配置（统一入口）
 * @description 配置项集中在「前端通用配置字典」中维护：字典编码 = 应用编码
 *   （APP_CODE，当前为 ops-console），其下每条取值即一个配置项（code = 配置项名，value = 配置值）。
 *   请求：POST /infra/dict-value/list，body { dictCode: APP_CODE }；
 *   整表一次请求后缓存，各配置项（公告业务类型 / 工作台 RSS / 版权信息等）共享同一份缓存，
 *   请求失败时清空缓存以便下次重试（失败与未配置同样返回空值，调用方按空值兜底）。
 * @note 前端应用配置归属 dict 字典（无归属类型）；后端系统参数归属 config 模块
 */

/** 应用配置字典编码（前端通用配置字典，编码即应用编码） */
const APP_CONFIG_DICT_CODE = APP_CODE;

/** 应用配置项编码（前端通用配置字典的取值 code，由后端维护） */
export const APP_CONFIG_CODE = {
  /** 公告业务类型：value = JSON 数组 [{ code, Name }] */
  announceBizType: 'AnnounceBizType',
  /** 公司名称 */
  companyName: 'CompanyName',
  /** 联系地址 */
  contactAddress: 'ContactAddress',
  /** 联系人 */
  contactName: 'ContactName',
  /** 联系电话 */
  contactPhone: 'ContactPhone',
  /** 版权声明文本（如 © 2026 xxx 版权所有） */
  copyright: 'CopyRight',
  /** ICP 备案号（如 京ICP备xxxxxxxx号） */
  icp: 'ICP',
  /** ICP 备案查询链接（如 https://beian.miit.gov.cn/） */
  icpLink: 'ICP_LINK',
  /** 工作台 RSS 小组件订阅源地址 */
  rssFeedUrl: 'WorkSpaceWeightRss',
} as const;

/** 应用配置缓存（整表：{ 配置项 code: value }） */
let appConfigCache: null | Promise<Record<string, string>> = null;

/**
 * 应用配置全量映射（前端通用配置字典）
 * @returns { 配置项 code: 配置值 }，请求失败返回空对象
 */
export function getAppConfig(): Promise<Record<string, string>> {
  if (appConfigCache) {
    return appConfigCache;
  }
  const promise = requestClient
    .post<DictValueDTO[]>('/infra/dict-value/list', {
      dictCode: APP_CONFIG_DICT_CODE,
    })
    .then((list) => {
      const config: Record<string, string> = {};
      for (const item of list ?? []) {
        if (item.code && item.value) {
          config[item.code] = item.value;
        }
      }
      return config;
    })
    .catch(() => ({}) as Record<string, string>);
  appConfigCache = promise;
  // 请求失败时移除缓存，保证下次调用可重新请求
  promise.catch(() => {
    appConfigCache = null;
  });
  return promise;
}

/** 读取单个配置项（未配置或请求失败返回空字符串） */
export async function getAppConfigValue(code: string): Promise<string> {
  const config = await getAppConfig();
  return config[code]?.trim() ?? '';
}

/** 公告业务类型选项：value 为 JSON 数组 [{ code, Name }] */
interface BizTypeItem {
  /** 业务类型编码 */
  code: string;
  /** 业务类型名称（后端 JSON 字段名为 Name，兼容 name） */
  Name?: string;
  name?: string;
}

/**
 * 公告业务类型下拉选项
 * @description 取配置项 AnnounceBizType，其 value 为 JSON 数组 [{ code, Name }]；
 * 解析失败或未配置时返回空数组（页面按无选项处理）
 */
export async function getAnnounceBizTypeOptions(): Promise<WebOption[]> {
  const value = await getAppConfigValue(APP_CONFIG_CODE.announceBizType);
  if (!value) {
    return [];
  }
  try {
    const list = JSON.parse(value) as BizTypeItem[];
    return list.map((item) => ({
      code: item.code,
      name: item.Name ?? item.name ?? item.code,
    }));
  } catch {
    return [];
  }
}

/** 工作台 RSS 订阅源地址（未配置返回 null，由小组件提示未配置） */
export async function getRssFeedUrl(): Promise<null | string> {
  const value = await getAppConfigValue(APP_CONFIG_CODE.rssFeedUrl);
  return value || null;
}

/** 版权信息（右上角「版权信息」弹窗展示） */
export interface AppCopyrightConfig {
  /** 公司名称 */
  companyName: string;
  /** 联系地址 */
  contactAddress: string;
  /** 联系人 */
  contactName: string;
  /** 联系电话 */
  contactPhone: string;
  /** 版权声明文本 */
  copyright: string;
  /** ICP 备案号 */
  icp: string;
  /** ICP 备案查询链接 */
  icpLink: string;
}

/**
 * 版权信息（CompanyName / ContactName / ContactPhone / ContactAddress / CopyRight / ICP / ICP_LINK）
 * @description 均取自应用配置字典，未配置的项为空字符串（展示时按空值隐藏该行）
 */
export async function getCopyrightConfig(): Promise<AppCopyrightConfig> {
  const config = await getAppConfig();
  const pick = (code: string) => config[code]?.trim() ?? '';
  return {
    companyName: pick(APP_CONFIG_CODE.companyName),
    contactAddress: pick(APP_CONFIG_CODE.contactAddress),
    contactName: pick(APP_CONFIG_CODE.contactName),
    contactPhone: pick(APP_CONFIG_CODE.contactPhone),
    copyright: pick(APP_CONFIG_CODE.copyright),
    icp: pick(APP_CONFIG_CODE.icp),
    icpLink: pick(APP_CONFIG_CODE.icpLink),
  };
}
