/**
 * 简易流程模型（飞书/钉钉式节点串）
 * @description 设计态的唯一数据结构：节点按顺序排列，分支用嵌套数组表达，不存坐标。
 * 保存时由 compiler.ts 编译成 BPMN XML（部署产物），并把模型本身内嵌到 process 的
 * documentation 中，用于下次无损还原。
 * - 发起人 / 结束 由渲染层固定，不进入 nodes
 * - 条件分支 / 并行分支 通过 branches 表达，每个分支是一条独立子链；
 *   条件分支的结构化条件存于 branch.conditionGroups（回填设计器用），branch.expression 为编译产物
 * - 延迟器（delay）编译为定时器中间捕获事件，delay 记录固定时长或固定时间
 */

/** 节点类型 */
export type SimpleNodeType =
  | 'approval'
  | 'cc'
  | 'condition'
  | 'delay'
  | 'parallel';

/** 表单字段权限（仅办理人节点）：未配置的字段默认只读 */
export type FormFieldPermission = 'EDIT' | 'HIDDEN' | 'READONLY' | 'REQUIRED';

/** 延迟配置（仅 delay） */
export interface SimpleDelay {
  /** 延迟方式：固定时长 / 固定时间 */
  mode: 'DATETIME' | 'DURATION';
  /** 固定时长数值（mode=DURATION） */
  duration?: number;
  /** 时长单位：分钟 / 小时 / 天（mode=DURATION） */
  timeUnit?: 'D' | 'H' | 'M';
  /** 固定时间（mode=DATETIME，ISO-8601 本地时间，如 2026-11-13T09:00:00） */
  dateTime?: string;
}

/** 多人审批方式（仅 approval，且节点存在多个审批人时才有意义） */
export type TaskModeType = 'AND' | 'NEXT' | 'OR';

/** 审批方式配置：会签（全部同意，任一驳回即终止） / 或签（一人同意即可） */
export interface SimpleTaskMode {
  /** 并行会签 / 顺序会签 / 或签 */
  type: TaskModeType;
}

/** 审批人为空时的处理方式 */
export type NoUserHandlerType = 'TO_ADMIN' | 'TO_NEXT' | 'TO_REFUSE' | 'TO_USER';

/** 审批人为空时的处理 */
export interface SimpleNoUserHandler {
  /** 审批人 id 串（type=TO_USER） */
  assigned?: string;
  type: NoUserHandlerType;
}

/** 审批人与发起人相同时的处理方式 */
export type SameRootType = 'TO_LEADER' | 'TO_SELF' | 'TO_SKIP';

/** 审批人与发起人相同时的处理 */
export interface SimpleSameRoot {
  /** 转交人 id 串（当前版本不使用，预留） */
  assigned?: string;
  type: SameRootType;
}

/** 审批超时后的动作 */
export type TimeoutAction = 'NOTIFY' | 'TO_PASS' | 'TO_REFUSE';

/** 审批限时配置 */
export interface SimpleTimeout {
  enable: boolean;
  /** 限时时长数值 */
  time?: number;
  /** 限时单位：分钟 / 小时 / 天 */
  timeUnit?: 'D' | 'H' | 'M';
  /** 超时后执行的动作 */
  type?: TimeoutAction;
}

/** 审批策略（仅 approval）：默认值不落库，编译为 approvalPolicy 扩展字段 */
export interface SimpleApprovalPolicy {
  needSign?: boolean;
  noUserHandler?: SimpleNoUserHandler;
  sameRoot?: SimpleSameRoot;
  taskMode?: SimpleTaskMode;
  timeout?: SimpleTimeout;
}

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
  /** 延迟器配置（仅 delay） */
  delay?: SimpleDelay;
  /** 字段权限（仅办理人节点）：字段编码 → 权限（只读为默认值，不落库） */
  formPermissions?: Record<string, FormFieldPermission>;
  /** 是否办理人节点（仅 approval）：办理人可按字段权限编辑表单 */
  handler?: boolean;
  /** 节点 id（同时作为 BPMN 元素 id） */
  id: string;
  /** 审批同意时是否需要签字（仅 approval，默认不需要） */
  needSign?: boolean;
  /** 审批人为空时的处理（仅 approval，默认自动通过） */
  noUserHandler?: SimpleNoUserHandler;
  /**
   * 发起人自选（仅 approval）：发起时由发起人选择审批人
   * @description 编译为变量表达式 `rootSelect_<节点id>`，发起时写入同名的流程变量
   */
  rootSelect?: { multiple: boolean };
  /** 审批人与发起人相同时的处理（仅 approval，默认由本人审批） */
  sameRoot?: SimpleSameRoot;
  /** 多人审批方式（仅 approval，默认或签） */
  taskMode?: SimpleTaskMode;
  /** 审批限时（仅 approval，默认不限时） */
  timeout?: SimpleTimeout;
  /** 节点名称 */
  name: string;
  type: SimpleNodeType;
}

/** 条件项（仅 condition）：字段与 wflow 条件配置一致，重新打开时原样回填 */
export interface SimpleCondition {
  /** 比较符：EQ / NEQ / GT / LT / HAS ... */
  compare?: string;
  /** 比较值（单值也存数组，与设计器一致） */
  compareVal?: any[];
  /** 条件类别：FORM 表单字段 / INITIATOR 发起人 */
  group?: string;
  /** [类别名, 字段名]，用于卡片文案展示 */
  name?: string[];
  /** 表单字段 key（group=FORM） */
  symbol?: string;
  /** 字段类型：TextInput / NumberInput / SelectInput / Org / Role */
  type?: string;
}

/** 条件组（仅 condition） */
export interface SimpleConditionGroup {
  conditions: SimpleCondition[];
  /** 组内条件关系：true=且 / false=或 */
  logic: boolean;
}

/** 分支 */
export interface SimpleBranch {
  /**
   * 条件组（仅 condition）
   * @description 结构化条件，重新打开设计器时回填可视化编辑区；
   * 旧模型无该字段时回落到 expression（仅保留直接表达式）
   */
  conditionGroups?: SimpleConditionGroup[];
  /** 条件组之间的关系：true=且 / false=或（仅 condition） */
  conditionLogic?: boolean;
  /** 条件表达式（仅 condition，如 ${amount > 100}），编译产物，供 compiler / 流程图摘要使用 */
  expression?: string;
  id: string;
  /** 分支名称，如 条件1 / 分支1 */
  name: string;
  /** 分支内的节点串 */
  nodes: SimpleFlowNode[];
  /** 手工填写的「直接表达式」（仅 condition）：非空时优先于条件组 */
  rawExpression?: string;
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
  delay: '延迟器',
  parallel: '并行分支',
};

/** 可选节点类型（插入面板顺序） */
export const SIMPLE_NODE_TYPES: SimpleNodeType[] = [
  'approval',
  'cc',
  'condition',
  'parallel',
  'delay',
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

/** 时长单位 → 中文 */
const DELAY_UNIT_LABELS: Record<'D' | 'H' | 'M', string> = {
  D: '天',
  H: '小时',
  M: '分钟',
};

/** 时长单位归一化：非法/缺省按小时 */
export function toDelayTimeUnit(value?: string): 'D' | 'H' | 'M' {
  return value === 'D' || value === 'M' || value === 'H' ? value : 'H';
}

/** 延迟配置 → 中文摘要（固定时间按 yyyy-MM-dd HH:mm 展示） */
export function delaySummary(delay?: SimpleDelay): string {
  if (!delay) {
    return '未设置延迟时间';
  }
  if (delay.mode === 'DATETIME') {
    const value = (delay.dateTime ?? '').trim();
    return value
      ? `延迟至 ${value.replace('T', ' ').slice(0, 16)}`
      : '未设置延迟时间';
  }
  const duration = Number(delay.duration);
  if (!Number.isFinite(duration) || duration <= 0) {
    return '未设置延迟时长';
  }
  return `延迟 ${duration} ${DELAY_UNIT_LABELS[delay.timeUnit ?? 'H']}`;
}

/** 创建节点（条件/并行分支默认 2 条分支，延迟器默认固定时长 1 小时） */
export function createNode(type: SimpleNodeType): SimpleFlowNode {
  const node: SimpleFlowNode = {
    id: createSimpleId('n'),
    name: SIMPLE_NODE_LABELS[type],
    type,
  };
  if (isGatewayNode(node)) {
    node.branches = [createBranch(type, 0), createBranch(type, 1)];
  }
  if (type === 'delay') {
    node.delay = { duration: 1, mode: 'DURATION', timeUnit: 'H' };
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
    case 'delay': {
      return delaySummary(node.delay);
    }
    case 'parallel': {
      return `${node.branches?.length ?? 0} 个分支并行执行`;
    }
    default: {
      let desc = '未设置审批人';
      if (node.autoMode) {
        desc = node.autoMode === 'refuse' ? '自动驳回' : '自动通过';
      } else if (node.rootSelect) {
        desc = '发起时选择审批人';
      } else if (node.assignee) {
        desc = `指定成员: ${node.assignee}`;
      } else if (node.candidateUsers) {
        desc = `候选用户: ${node.candidateUsers}`;
      } else if (node.candidateGroups) {
        desc = `候选组: ${node.candidateGroups}`;
      }
      if (node.handler) {
        desc = `${desc} · 字段权限 ${Object.keys(node.formPermissions ?? {}).length} 项`;
      }
      return desc;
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
