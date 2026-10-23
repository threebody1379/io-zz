/**
 * 简易流程模型（飞书/钉钉式节点串）
 * @description 设计态的唯一数据结构：节点按顺序排列，分支用嵌套数组表达，不存坐标。
 * 保存时由 compiler.ts 编译成 BPMN XML（部署产物），并把模型本身内嵌到 process 的
 * documentation 中，用于下次无损还原。
 * - 发起人 / 结束 由渲染层固定，不进入 nodes
 * - 条件分支 / 并行分支 通过 branches 表达，每个分支是一条独立子链
 */

/** 节点类型 */
export type SimpleNodeType = 'approval' | 'cc' | 'condition' | 'parallel';

/** 节点 */
export interface SimpleFlowNode {
  /** 指定成员（Flowable assignee） */
  assignee?: string;
  /**
   * 自动处理（仅 approval）：不生成用户任务，由后端服务任务直接通过/驳回
   * @description pass = 自动通过，refuse = 自动驳回
   */
  autoMode?: 'pass' | 'refuse';
  /** 分支（仅 condition / parallel） */
  branches?: SimpleBranch[];
  /** 候选组（Flowable candidateGroups） */
  candidateGroups?: string;
  /** 候选用户（Flowable candidateUsers） */
  candidateUsers?: string;
  /** 抄送人（仅 cc） */
  ccUsers?: string;
  /** 节点 id（同时作为 BPMN 元素 id） */
  id: string;
  /**
   * 发起人自选（仅 approval）：发起时由发起人选择审批人
   * @description 编译为变量表达式 `rootSelect_<节点id>`，发起时写入同名的流程变量
   */
  rootSelect?: { multiple: boolean };
  /** 节点名称 */
  name: string;
  type: SimpleNodeType;
}

/** 分支 */
export interface SimpleBranch {
  /** 条件表达式（仅 condition，如 ${amount > 100}） */
  expression?: string;
  id: string;
  /** 分支名称，如 条件1 / 分支1 */
  name: string;
  /** 分支内的节点串 */
  nodes: SimpleFlowNode[];
}

/** 流程模型 */
export interface SimpleFlowModel {
  nodes: SimpleFlowNode[];
  version: 1;
}

/** 节点类型 → 中文名 */
export const SIMPLE_NODE_LABELS: Record<SimpleNodeType, string> = {
  approval: '审批人',
  cc: '抄送人',
  condition: '条件分支',
  parallel: '并行分支',
};

/** 可选节点类型（插入面板顺序） */
export const SIMPLE_NODE_TYPES: SimpleNodeType[] = [
  'approval',
  'cc',
  'condition',
  'parallel',
];

/** 是否分支类节点 */
export function isGatewayNode(node: SimpleFlowNode): boolean {
  return node.type === 'condition' || node.type === 'parallel';
}

let idSeed = 0;

/** 生成节点/分支 id（字母开头，可直接作为 BPMN 元素 id） */
export function createSimpleId(prefix: string): string {
  idSeed += 1;
  return `${prefix}_${idSeed.toString(36)}${Math.floor(Math.random() * 1e4).toString(36)}`;
}

/** 创建分支 */
export function createBranch(
  type: SimpleNodeType,
  index: number,
): SimpleBranch {
  const base = type === 'parallel' ? '分支' : '条件';
  return {
    id: createSimpleId('b'),
    name: `${base}${index + 1}`,
    nodes: [],
  };
}

/** 创建节点（条件/并行分支默认 2 条分支） */
export function createNode(type: SimpleNodeType): SimpleFlowNode {
  const node: SimpleFlowNode = {
    id: createSimpleId('n'),
    name: SIMPLE_NODE_LABELS[type],
    type,
  };
  if (isGatewayNode(node)) {
    node.branches = [createBranch(type, 0), createBranch(type, 1)];
  }
  return node;
}

/** 空模型 */
export function createEmptyModel(): SimpleFlowModel {
  return { nodes: [], version: 1 };
}

/** 节点卡片摘要（第二行） */
export function nodeSummary(node: SimpleFlowNode): string {
  switch (node.type) {
    case 'cc': {
      return node.ccUsers ? `抄送: ${node.ccUsers}` : '未设置抄送人';
    }
    case 'condition': {
      const count = node.branches?.length ?? 0;
      const first = node.branches?.[0]?.expression;
      return first ? `条件: ${first}` : `${count} 个条件`;
    }
    case 'parallel': {
      return `${node.branches?.length ?? 0} 个分支并行执行`;
    }
    default: {
      if (node.autoMode) {
        return node.autoMode === 'refuse' ? '自动驳回' : '自动通过';
      }
      if (node.rootSelect) {
        return '发起时选择审批人';
      }
      if (node.assignee) {
        return `指定成员: ${node.assignee}`;
      }
      if (node.candidateUsers) {
        return `候选用户: ${node.candidateUsers}`;
      }
      if (node.candidateGroups) {
        return `候选组: ${node.candidateGroups}`;
      }
      return '未设置审批人';
    }
  }
}

/** 节点位置（所在数组 + 下标） */
export interface NodeLocation {
  index: number;
  list: SimpleFlowNode[];
  node: SimpleFlowNode;
}

/** 深度查找节点 */
export function findNodeLocation(
  list: SimpleFlowNode[],
  id: string,
): NodeLocation | null {
  for (const [index, node] of list.entries()) {
    if (node.id === id) {
      return { index, list, node };
    }
    for (const branch of node.branches ?? []) {
      const found = findNodeLocation(branch.nodes, id);
      if (found) {
        return found;
      }
    }
  }
  return null;
}

/** 分支位置 */
export interface BranchLocation {
  branch: SimpleBranch;
  index: number;
  list: SimpleBranch[];
}

/** 深度查找分支 */
export function findBranchLocation(
  list: SimpleFlowNode[],
  id: string,
): BranchLocation | null {
  for (const node of list) {
    const branches = node.branches ?? [];
    const index = branches.findIndex((branch) => branch.id === id);
    if (index !== -1) {
      return { branch: branches[index] as SimpleBranch, index, list: branches };
    }
    for (const branch of branches) {
      const found = findBranchLocation(branch.nodes, id);
      if (found) {
        return found;
      }
    }
  }
  return null;
}

/** 统计节点总数（含分支内节点），用于展示 */
export function countNodes(list: SimpleFlowNode[]): number {
  return list.reduce(
    (total, node) =>
      total +
      1 +
      (node.branches ?? []).reduce(
        (sum, branch) => sum + countNodes(branch.nodes),
        0,
      ),
    0,
  );
}
