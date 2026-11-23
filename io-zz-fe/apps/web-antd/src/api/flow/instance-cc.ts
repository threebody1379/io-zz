import type { BaseDTO, PageParams, PageResult } from '../common';
import type { InstanceDTO, InstanceStatus } from './instance';

import { requestClient } from '#/api/request';

/**
 * 流程抄送（「抄送我的」）模块接口
 * @description 对接 flow-server /instance-cc/**：
 * - 抄送记录由服务端在流程流经抄送节点后自动生成，前端只读
 * - 「抄送我的」按 ccPersonId（当前登录用户ID）查询，needInstance=true 返回申请单摘要
 * - 申请标题 / 状态不属于抄送记录本身，由后端按所属申请单预过滤
 * - 查询接口以 POST + JSON body 提交筛选条件，空字段不传（空字符串会触发参数校验失败）
 */

/** 流程抄送记录 */
export interface InstanceCcDTO extends BaseDTO {
  /** 流程实例（申请单）ID */
  instanceId?: number;
  /** 抄送节点ID（BPMN 元素ID） */
  nodeId?: string;
  /** 抄送节点名称 */
  nodeName?: string;
  /** 抄送人ID（iam 用户ID） */
  ccPersonId?: number;
  /** 所属申请单摘要（needInstance=true 时返回） */
  instance?: InstanceDTO;
}

/** 抄送记录列表查询参数（POST /instance-cc/list，对应后端 ListReq） */
export interface InstanceCcQuery {
  /** 记录 ID */
  id?: number;
  /** 记录 ID 集合（IN 查询） */
  ids?: number[];
  /** 流程实例（申请单）ID */
  instanceId?: number;
  /** 抄送人ID（「抄送我的」传当前登录用户ID） */
  ccPersonId?: number;
  /** 申请标题（模糊匹配） */
  titleLike?: string;
  /** 申请单状态 */
  status?: InstanceStatus;
  /** 是否返回申请单摘要 */
  needInstance?: boolean;
  /** 查询行数上限（后端默认 200） */
  limitSize?: number;
}

/** 抄送记录分页查询参数 */
export interface InstanceCcPageQuery extends PageParams {
  /** 流程实例（申请单）ID */
  instanceId?: number;
  /** 抄送人ID（「抄送我的」传当前登录用户ID） */
  ccPersonId?: number;
  /** 申请标题（模糊匹配） */
  titleLike?: string;
  /** 申请单状态 */
  status?: InstanceStatus;
  /** 是否返回申请单摘要（列表展示申请信息时传 true） */
  needInstance?: boolean;
}

/**
 * 分页查询抄送记录
 * @description POST /instance-cc/page
 */
export async function getInstanceCcPageApi(params: InstanceCcPageQuery) {
  return requestClient.post<PageResult<InstanceCcDTO>>(
    '/flow/instance-cc/page',
    params,
  );
}

/**
 * 抄送记录列表
 * @description POST /instance-cc/list
 */
export async function getInstanceCcListApi(params?: InstanceCcQuery) {
  return requestClient.post<InstanceCcDTO[]>(
    '/flow/instance-cc/list',
    params ?? {},
  );
}
