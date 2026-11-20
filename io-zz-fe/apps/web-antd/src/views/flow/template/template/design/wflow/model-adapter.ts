/**
 * wflow 设计器模型 ↔ 简易流程模型（SimpleFlowModel）
 * @description wflow 用「链表 + 网关分支数组」描述流程：节点各自带 id/type/props，
 * 网关节点用 props.branch（分支头节点）与 branch（分支内的节点数组）成对表达；
 * 本项目的 SimpleFlowModel 用嵌套数组表达同一件事，二者语义一一对应：
 * - Start         → 不进入模型（发起人由 compiler 固定生成）
 * - Approval      → approval（assignee / candidateUsers / candidateGroups）；
 *   props.isHandler 的「办理人」节点额外带 handler + formPermissions（字段权限）
 * - Cc            → cc（ccUsers）
 * - Delay         → delay（固定时长 / 固定时间，编译为定时器中间事件）
 * - Gateway(Exclusive) → condition（branches 的 expression 由条件组编译）
 * - Gateway(Parallel)  → parallel
 * 审批人规则：指定人员 / 部门主管 / 逐级部门主管 / 指定部门主管 / 系统角色 / 工作组 / 发起人自己
 * 均可编译；其中需要运行期解析的规则（部门主管、角色、工作组成员等）编译为 ${wflowAssignee.xxx} 表达式，
 * 由 flow-server 的 WflowAssigneeExpression 结合 iam 组织数据解析；无法映射的规则以 warnings 返回，
 * 由调用方拦截保存
 */
import type {
  FormFieldPermission,
  NoUserHandlerType,
  SameRootType,
  SimpleBranch,
  SimpleCondition,
  SimpleConditionGroup,
  SimpleFlowModel,
  SimpleFlowNode,
  SimpleNoUserHandler,
  SimpleTaskMode,
  TaskModeType,
  TimeoutAction,
} from '../simple/model';

import { toDelayTimeUnit } from '../simple/model';

/** 条件配置里的表单字段类型 → 比较语义（与 utils/ConditionCompare.js 的 ProcessCondition.FORM 一致） */
const FORM_FIELD_VALUE_TYPES: Record<string, string> = {
  NumberInput: 'number',
  // 单选/下拉的取值是选项编码，按字符串做等值比较
  SelectInput: 'string',
  TextInput: 'string',
};

/** wflow 节点（结构沿用上游，字段按实际使用声明） */
export interface WflowNode {
  branch?: WflowNode[][];
  branchNodes?: WflowNode[];
  childId?: null | string;
  id: string;
  name: string;
  parentId?: null | string;
  props?: Record<string, any>;
  type: string;
}

/** 条件项（wflow 条件组内的一条比较） */
export interface WflowCondition {
  compare?: null | string;
  compareVal?: any[];
  group?: null | string;
  name?: string[];
  symbol?: null | string;
  type?: null | string;
}

/** 条件组 */
export interface WflowConditionGroup {
  conditions?: WflowCondition[];
  logic?: boolean;
}

/** 转换结果 */
export interface ConvertResult {
  model: SimpleFlowModel;
  /** 无法编译为 Flowable 的配置项（保存前应提示用户） */
  warnings: string[];
}

/** 审批规则中文名（用于告警文案） */
const RULE_LABELS: Record<string, string> = {
  ASSIGN_DEPT: '指定部门主管',
  ASSIGN_GROUP: '工作组',
  ASSIGN_ROLE: '系统角色',
  ASSIGN_USER: '指定人员',
  LEADER: '部门主管',
  LEADER_TOP: '逐级部门主管',
  ROOT_SELECT: '发起人自选',
  ROOT_SELF: '发起人自己',
};

/** 数值比较符 → UEL 运算符 */
const NUMBER_OPERATORS: Record<string, string> = {
  EQ: '==',
  GT: '>',
  GT_EQ: '>=',
  LT: '<',
  LT_EQ: '<=',
  NEQ: '!=',
};

/** 字符串比较符 → UEL 运算符 */
const STRING_OPERATORS: Record<string, string> = {
  EQ: '==',
  NEQ: '!=',
};

/** 数值渲染 */
function renderNumber(value: any): null | string {
  if (value === undefined || value === null || value === '') {
    return null;
  }
  const num = Number(value);
  return Number.isNaN(num) ? null : String(num);
}

/** 字符串渲染（UEL 用单引号，内部单引号转义） */
function renderString(value: any): string {
  return `'${String(value).replaceAll('\\', '\\\\').replaceAll("'", "\\'")}'`;
}

/**
 * 单条条件 → UEL 表达式片段
 * @returns 表达式；无法表达时返回 null
 */
function conditionToExpression(cd: WflowCondition): null | string {
  const fieldKey = cd.symbol;
  const valueType =
    cd.group === 'FORM' && cd.type ? FORM_FIELD_VALUE_TYPES[cd.type] : undefined;
  if (!valueType || !fieldKey || !cd.compare) {
    return null;
  }
  const values = Array.isArray(cd.compareVal) ? cd.compareVal : [];

  if (valueType === 'number') {
    if (cd.compare === 'BT') {
      const [left, right] = [renderNumber(values[0]), renderNumber(values[1])];
      if (left === null || right === null) {
        return null;
      }
      return `${fieldKey} >= ${left} && ${fieldKey} <= ${right}`;
    }
    if (cd.compare === 'IN') {
      const list = values
        .map((value) => renderNumber(value))
        .filter((value): value is string => value !== null);
      return list.length > 0 ? `${fieldKey} in [${list.join(', ')}]` : null;
    }
    const operator = NUMBER_OPERATORS[cd.compare];
    const value = renderNumber(values[0]);
    return operator && value !== null ? `${fieldKey} ${operator} ${value}` : null;
  }

  if (valueType === 'string') {
    if (cd.compare === 'HAS' || cd.compare === 'NHAS') {
      const value = values[0];
      if (value === undefined || value === null || value === '') {
        return null;
      }
      const operator = cd.compare === 'HAS' ? '>=' : '<';
      return `${fieldKey}.indexOf(${renderString(value)}) ${operator} 0`;
    }
    if (cd.compare === 'IN') {
      const list = values
        .filter((value) => value !== undefined && value !== null && value !== '')
        .map((value) => renderString(value));
      return list.length > 0 ? `${fieldKey} in [${list.join(', ')}]` : null;
    }
    const operator = STRING_OPERATORS[cd.compare];
    const value = values[0];
    return operator && value !== undefined && value !== null && value !== ''
      ? `${fieldKey} ${operator} ${renderString(value)}`
      : null;
  }

  return null;
}

/**
 * 条件配置（组 + 条件）→ 分支表达式
 * @description 组内按 group.logic（且/或）连接，组间按 props.logic 连接；
 * 返回空串表示该分支无附加条件（对应 wflow 的“默认条件”分支）
 */
function buildExpression(
  props: Record<string, any> | undefined,
  nodeName: string,
  warnings: string[],
): string {
  // 直接填写的表达式优先（已有流程回填、或复杂表达式直接用文本框输入）
  const raw = (props?.expression ?? '').toString().trim();
  if (raw) {
    return raw;
  }
  const groups = (props?.groups ?? []) as WflowConditionGroup[];
  const groupTexts: string[] = [];
  let unsupported = 0;

  for (const group of groups) {
    const items = (group.conditions ?? []) as WflowCondition[];
    const texts: string[] = [];
    for (const item of items) {
      const expression = conditionToExpression(item);
      if (expression) {
        texts.push(expression);
      } else if (item.group || item.type) {
        unsupported += 1;
      }
    }
    if (texts.length === 0) {
      continue;
    }
    const joiner = group.logic === false ? ' || ' : ' && ';
    groupTexts.push(texts.length > 1 ? `(${texts.join(joiner)})` : (texts[0] as string));
  }

  if (unsupported > 0) {
    warnings.push(
      `${nodeName}：有 ${unsupported} 条条件暂不支持编译（发起人/部门/角色类条件需后端提供变量）`,
    );
  }
  if (groupTexts.length === 0) {
    return '';
  }
  const joiner = props?.logic === false ? ' || ' : ' && ';
  return groupTexts.length > 1 ? groupTexts.join(joiner) : (groupTexts[0] as string);
}

/** 组织项 id 列表 → 逗号串 */
function idsOf(list: any[] | undefined): string {
  return (list ?? [])
    .map((item) => (item?.id === undefined ? '' : String(item.id)))
    .filter(Boolean)
    .join(',');
}

/**
 * 审批人表达式 Bean
 * @description 「部门主管 / 逐级部门主管 / 指定部门主管 / 系统角色 / 工作组」在设计态拿不到具体人，
 * 只能交给运行时解析；后端注册同名 Spring Bean（见 zz-server-flow 的 WflowAssigneeExpression），
 * Flowable 在任务创建时调用，内部经 iam 的 /user/list、/org/tree、/org/list、/role/list 契约解析主管与角色成员，
 * 工作组则查 flow 模块自维护的 flow_work_group / flow_work_group_member（只取启用组）
 */
const ASSIGNEE_BEAN = 'wflowAssignee';

/** 取正整数参数（防止设计器里出现空值/0） */
function positiveInt(value: any, fallback = 1): number {
  const num = Number(value);
  return Number.isFinite(num) && num > 0 ? Math.trunc(num) : fallback;
}

/** 审批策略默认值：与当前实际执行语义一致，等于默认值时既不落模型也不写入 BPMN */
const DEFAULT_TASK_MODE: TaskModeType = 'OR';
const DEFAULT_NO_USER: NoUserHandlerType = 'TO_NEXT';
const DEFAULT_SAME_ROOT: SameRootType = 'TO_SELF';
const DEFAULT_TIMEOUT_ACTION: TimeoutAction = 'TO_PASS';

const TASK_MODES = new Set<TaskModeType>(['AND', 'NEXT', 'OR']);
const NO_USER_HANDLERS = new Set<NoUserHandlerType>([
  'TO_ADMIN',
  'TO_NEXT',
  'TO_REFUSE',
  'TO_USER',
]);
const SAME_ROOTS = new Set<SameRootType>([
  'TO_LEADER',
  'TO_SELF',
  'TO_SKIP',
]);
const TIMEOUT_ACTIONS = new Set<TimeoutAction>([
  'NOTIFY',
  'TO_PASS',
  'TO_REFUSE',
]);

/** 审批策略各项中文名（用于「后端暂未支持」提示） */
const SAME_ROOT_LABELS: Record<string, string> = {
  TO_LEADER: '转给直属主管',
  TO_SELF: '自己审批',
  TO_SKIP: '跳过任务',
};

/**
 * 节点是否存在多个审批人
 * @description 会签/或签只对多人才有意义：部门主管（LEADER）、发起人自己（ROOT_SELF）固定单人，
 * 其余规则在设计态人数未知或明确可多人，按「可能多人」处理
 */
function hasMultipleApprovers(props: Record<string, any>): boolean {
  switch (props.ruleType) {
    case 'ASSIGN_DEPT':
    case 'ASSIGN_GROUP':
    case 'ASSIGN_ROLE':
    case 'LEADER_TOP':
    case 'ROOT_SELECT': {
      return true;
    }
    case 'ASSIGN_USER': {
      return idsOf(props.assignUser).includes(',');
    }
    default: {
      return false;
    }
  }
}

/**
 * 审批策略 → 模型
 * @description 会签方式 / 签字 / 无人处理 / 同人处理 / 限时：默认值不落库，
 * 避免每个审批节点都带一坨默认配置（回填时按默认值补齐）
 */
function applyApprovalPolicy(
  props: Record<string, any>,
  flowNode: SimpleFlowNode,
): void {
  // 会签/或签只对多审批人生效：单人审批时不落库（归一化为默认的或签）
  const taskModeType = String(props.taskMode?.type ?? DEFAULT_TASK_MODE);
  if (
    taskModeType !== DEFAULT_TASK_MODE &&
    TASK_MODES.has(taskModeType as TaskModeType) &&
    hasMultipleApprovers(props)
  ) {
    flowNode.taskMode = { type: taskModeType as TaskModeType };
  }

  if (props.needSign === true) {
    flowNode.needSign = true;
  }

  const noUserType = String(props.noUserHandler?.type ?? DEFAULT_NO_USER);
  if (
    NO_USER_HANDLERS.has(noUserType as NoUserHandlerType) &&
    noUserType !== DEFAULT_NO_USER
  ) {
    const noUserHandler: SimpleNoUserHandler = {
      type: noUserType as NoUserHandlerType,
    };
    const assigned = idsOf(props.noUserHandler?.assigned);
    if (assigned) {
      noUserHandler.assigned = assigned;
    }
    flowNode.noUserHandler = noUserHandler;
  }

  const sameRootType = String(props.sameRoot?.type ?? DEFAULT_SAME_ROOT);
  if (
    SAME_ROOTS.has(sameRootType as SameRootType) &&
    sameRootType !== DEFAULT_SAME_ROOT
  ) {
    flowNode.sameRoot = { type: sameRootType as SameRootType };
  }

  if (props.timeout?.enable === true) {
    const action = String(props.timeout?.type ?? DEFAULT_TIMEOUT_ACTION);
    flowNode.timeout = {
      enable: true,
      time: positiveInt(props.timeout?.time, 1),
      timeUnit: toDelayTimeUnit(props.timeout?.timeUnit),
      type: (TIMEOUT_ACTIONS.has(action as TimeoutAction)
        ? action
        : DEFAULT_TIMEOUT_ACTION) as TimeoutAction,
    };
  }
}

/**
 * 后端尚未生效的审批策略
 * @description 会签（taskMode）、审批人为空处理（noUserHandler）、审批限时（timeout）
 * 已由运行时消费；审批签字与同人处理仍未接入，与默认行为不一致时必须提示，
 * 避免用户以为配置已生效（保存前由调用方拦截）
 */
function unsupportedPolicyNotes(props: Record<string, any>): string[] {
  const notes: string[] = [];
  // 自定义通过比例已下线（会签按「全部同意」处理），存量配置需要显式改选
  if (String(props.taskMode?.type ?? DEFAULT_TASK_MODE) === 'CUSTOM') {
    notes.push('自定义通过比例已下线，请改选并行会签 / 顺序会签 / 或签');
  }
  if (props.needSign === true) {
    notes.push('审批签字当前不生效');
  }
  const sameRootType = String(props.sameRoot?.type ?? DEFAULT_SAME_ROOT);
  if (sameRootType === 'TO_LEADER' || sameRootType === 'TO_SKIP') {
    notes.push(
      `审批人与发起人相同时「${SAME_ROOT_LABELS[sameRootType] ?? sameRootType}」当前由本人审批`,
    );
  }
  return notes;
}

/** 审批节点 → SimpleFlowNode */
function convertApproval(node: WflowNode, warnings: string[]): SimpleFlowNode {
  const props = node.props ?? {};
  const flowNode: SimpleFlowNode = {
    id: node.id,
    name: node.name,
    type: 'approval',
  };

  // 办理人节点：记录字段权限（只读为默认值，不落库）
  if (props.isHandler === true) {
    flowNode.handler = true;
    const permissions = normalizeFormPermissions(props.fieldPermissions);
    if (Object.keys(permissions).length > 0) {
      flowNode.formPermissions = permissions;
    }
  }

  // 自动通过 / 自动驳回：无需审批人，编译为服务任务交给后端 Bean
  if (props.mode === 'AUTO_PASS' || props.mode === 'AUTO_REFUSE') {
    flowNode.autoMode = props.mode === 'AUTO_REFUSE' ? 'refuse' : 'pass';
    return flowNode;
  }
  if (props.mode && props.mode !== 'USER') {
    warnings.push(`${node.name}：审批方式「${props.mode}」暂不支持`);
    return flowNode;
  }

  switch (props.ruleType) {
    case 'ASSIGN_DEPT': {
      // 指定部门的主管：部门 id 在设计态已知，主管人由运行期按「部门 + 主管岗位」查
      const deptIds = idsOf(props.assignDept?.dept);
      if (!deptIds) {
        warnings.push(`${node.name}：未选择部门`);
        break;
      }
      flowNode.candidateUsers = `\${${ASSIGNEE_BEAN}.deptLeadersOf(execution, '${deptIds}')}`;
      break;
    }
    case 'ASSIGN_ROLE': {
      // 系统角色：角色成员由运行期按角色（含子角色）展开为候选用户，
      // 不使用 candidateGroups（Flowable 组身份需另建组体系，iam 侧未维护）
      const roleIds = idsOf(props.assignRole);
      if (roleIds) {
        flowNode.candidateUsers = `\${${ASSIGNEE_BEAN}.usersOfRoles(execution, '${roleIds}')}`;
      } else {
        warnings.push(`${node.name}：未选择系统角色`);
      }
      break;
    }
    case 'ASSIGN_GROUP': {
      // 工作组：组成员由 flow-server 自维护，运行期展开为候选用户；
      // 同样不使用 candidateGroups（组ID不是 Flowable 组身份）
      const groupIds = idsOf(props.assignGroup);
      if (groupIds) {
        flowNode.candidateUsers = `\${${ASSIGNEE_BEAN}.usersOfGroups(execution, '${groupIds}')}`;
      } else {
        warnings.push(`${node.name}：未选择工作组`);
      }
      break;
    }
    case 'ASSIGN_USER': {
      const users = idsOf(props.assignUser);
      if (!users) {
        warnings.push(`${node.name}：未指定审批人`);
      } else if (users.includes(',')) {
        flowNode.candidateUsers = users;
      } else {
        flowNode.assignee = users;
      }
      break;
    }
    case 'LEADER': {
      // 发起人所在部门向上第 level 级的主管（level=1 即直属主管）
      const level = positiveInt(props.leader?.level, 1);
      const emptySkip = props.leader?.emptySkip === true;
      flowNode.assignee = `\${${ASSIGNEE_BEAN}.deptLeader(execution, ${level}, ${emptySkip})}`;
      break;
    }
    case 'LEADER_TOP': {
      // 从第 level 级一直到最顶层的主管，可能多人 → 候选用户
      const level = positiveInt(props.leaderTop?.level, 1);
      const toEnd = props.leaderTop?.toEnd === true;
      flowNode.candidateUsers = `\${${ASSIGNEE_BEAN}.deptLeaders(execution, ${level}, ${toEnd})}`;
      break;
    }
    case 'ROOT_SELF': {
      // 发起人自己：Flowable 中 initiator 由 startEvent 的 flowable:initiator 注入
      flowNode.assignee = '${initiator}';
      break;
    }
    case 'ROOT_SELECT': {
      // 发起人自选：任务不绑定具体人，编译为变量表达式 rootSelect_<节点id>，
      // 发起时由前端选人并写入同名流程变量（单选 assignee / 多选 candidateUsers）
      flowNode.rootSelect = { multiple: props.rootSelect?.multiple === true };
      break;
    }
    default: {
      const label = RULE_LABELS[props.ruleType as string] ?? String(props.ruleType);
      warnings.push(`${node.name}：审批规则「${label}」需发起时选人，暂不支持编译为 Flowable 任务`);
    }
  }

  // 审批策略随模型落库（编译为 approvalPolicy 扩展字段）；运行时尚未接入的项先提示
  applyApprovalPolicy(props, flowNode);
  const notes = unsupportedPolicyNotes(props);
  if (notes.length > 0) {
    warnings.push(`${node.name}：${notes.join('；')}`);
  }

  return flowNode;
}

/** 抄送节点 → SimpleFlowNode */
function convertCc(node: WflowNode, warnings: string[]): SimpleFlowNode {
  const props = node.props ?? {};
  const flowNode: SimpleFlowNode = {
    ccUsers: idsOf(props.assignUser),
    id: node.id,
    name: node.name,
    type: 'cc',
  };
  if (props.ruleType && props.ruleType !== 'ASSIGN_USER') {
    const label = RULE_LABELS[props.ruleType as string] ?? String(props.ruleType);
    warnings.push(`${node.name}：抄送规则「${label}」暂不支持，请改为指定人员`);
  }
  return flowNode;
}

/** 字段权限枚举（与前端 FormFieldPermission、后端 FormFieldPermission 一致） */
const FIELD_PERMISSIONS = new Set<FormFieldPermission>([
  'EDIT',
  'HIDDEN',
  'READONLY',
  'REQUIRED',
]);

/** 字段权限归一化：仅保留合法非默认（非只读）项 */
function normalizeFormPermissions(
  raw: unknown,
): Record<string, FormFieldPermission> {
  if (!raw || typeof raw !== 'object') {
    return {};
  }
  const result: Record<string, FormFieldPermission> = {};
  for (const [key, value] of Object.entries(raw as Record<string, unknown>)) {
    const permission = String(value) as FormFieldPermission;
    if (key && permission !== 'READONLY' && FIELD_PERMISSIONS.has(permission)) {
      result[key] = permission;
    }
  }
  return result;
}

/** ISO-8601 本地时间（yyyy-MM-ddTHH:mm[:ss]，与 el-date-picker 的 value-format 一致） */
function isIsoLocalDateTime(value: string): boolean {
  return /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(value);
}

/** 延迟节点 → SimpleFlowNode */
function convertDelay(node: WflowNode, warnings: string[]): SimpleFlowNode {
  const props = node.props ?? {};
  const flowNode: SimpleFlowNode = {
    id: node.id,
    name: node.name,
    type: 'delay',
  };
  if (props.mode === 'DATETIME') {
    const dateTime = String(props.dateTime ?? '').trim();
    if (isIsoLocalDateTime(dateTime)) {
      flowNode.delay = { dateTime, mode: 'DATETIME' };
      return flowNode;
    }
    warnings.push(`${node.name}：延迟时间未设置或格式不正确，已按 1 小时延迟处理`);
    flowNode.delay = { duration: 1, mode: 'DURATION', timeUnit: 'H' };
    return flowNode;
  }
  const duration = positiveInt(props.duration, 0);
  if (duration <= 0) {
    warnings.push(`${node.name}：延迟时长未设置，已按 1 小时延迟处理`);
  }
  flowNode.delay = {
    duration: duration || 1,
    mode: 'DURATION',
    timeUnit: toDelayTimeUnit(props.timeUnit),
  };
  return flowNode;
}

/** 条件组深拷贝（只保留设计器认识的字段，避免把临时态写进模型） */
function cloneConditionGroups(groups: unknown): SimpleConditionGroup[] {
  if (!Array.isArray(groups)) {
    return [];
  }
  return groups.map((group: any) => ({
    conditions: (Array.isArray(group?.conditions) ? group.conditions : []).map(
      (cd: any): SimpleCondition => ({
        compare: cd?.compare,
        compareVal: Array.isArray(cd?.compareVal) ? [...cd.compareVal] : [],
        group: cd?.group,
        name: Array.isArray(cd?.name) ? [...cd.name] : [],
        symbol: cd?.symbol,
        type: cd?.type,
      }),
    ),
    logic: group?.logic !== false,
  }));
}

/** 网关节点 → 条件/并行分支节点 */
function convertGateway(node: WflowNode, warnings: string[]): SimpleFlowNode {
  const props = node.props ?? {};
  const gatewayType = props.type as string;
  const isParallel = gatewayType === 'Parallel';
  const heads = (props.branch ?? []) as WflowNode[];
  const chains = (node.branch ?? []) as WflowNode[][];

  const branches: SimpleBranch[] = chains.map((chain, index) => {
    const head =
      heads[index] ??
      ({ id: `${node.id}_b${index}`, name: '', props: {} } as WflowNode);
    const branch: SimpleBranch = {
      expression: isParallel
        ? undefined
        : buildExpression(head.props, `${node.name}-${head.name || index + 1}`, warnings) ||
          undefined,
      id: head.id,
      name: head.name || `${isParallel ? '分支' : '条件'}${index + 1}`,
      nodes: convertChain(chain, warnings),
    };
    if (!isParallel) {
      // 结构化条件随模型落库，重新打开时才能回填条件组（expression 仅为编译产物）
      const conditionGroups = cloneConditionGroups(head.props?.groups).filter(
        (group) => group.conditions.length > 0,
      );
      if (conditionGroups.length > 0) {
        branch.conditionGroups = conditionGroups;
      }
      branch.conditionLogic = head.props?.logic !== false;
      const rawExpression = String(head.props?.expression ?? '').trim();
      if (rawExpression) {
        branch.rawExpression = rawExpression;
      }
    }
    return branch;
  });

  if (!isParallel) {
    // 编译期只把最后一个无条件分支当作网关 default，其余无条件分支会被无条件流出线抢走流转
    const defaultIndex = branches
      .map((branch) => branch.expression)
      .lastIndexOf(undefined);
    branches.forEach((branch, index) => {
      if (!branch.expression && index !== defaultIndex) {
        warnings.push(
          `${node.name}：分支「${branch.name}」未设置条件，仅最后一个无条件分支会作为默认分支`,
        );
      }
    });
  }

  return {
    branches,
    // 网关 id 去掉上游的 _fork 后缀，避免编译后出现 xxx_fork_split
    id: node.id.replace(/_fork$/, ''),
    name: node.name,
    type: isParallel ? 'parallel' : 'condition',
  };
}

/** 一条节点链 → SimpleFlowNode[] */
function convertChain(nodes: WflowNode[], warnings: string[]): SimpleFlowNode[] {
  const result: SimpleFlowNode[] = [];
  for (const node of nodes ?? []) {
    switch (node.type) {
      case 'Approval': {
        result.push(convertApproval(node, warnings));
        break;
      }
      case 'Cc': {
        result.push(convertCc(node, warnings));
        break;
      }
      case 'Delay': {
        result.push(convertDelay(node, warnings));
        break;
      }
      case 'Gateway': {
        result.push(convertGateway(node, warnings));
        break;
      }
      case 'Start': {
        // 发起人由 compiler 固定生成
        break;
      }
      default: {
        warnings.push(`${node.name || node.id}：节点类型 ${node.type} 暂不支持`);
      }
    }
  }
  return result;
}

/**
 * wflow 设计器模型 → SimpleFlowModel
 * @param nodes 设计器 modelValue（顶层节点数组，首节点为 Start）
 */
export function wflowToSimple(nodes: WflowNode[]): ConvertResult {
  const warnings: string[] = [];
  const model: SimpleFlowModel = {
    nodes: convertChain(nodes ?? [], warnings),
    version: 1,
  };
  return { model, warnings };
}

/** 组织项 id → 名称映射（回显补名用，缺失时以 id 占位） */
export type OrgNameMap = Partial<
  Record<'dept' | 'group' | 'role' | 'user', Map<string, string>>
>;

/** 审批人 id 串 → assignUser 列表（name 优先取名称映射，缺失时以 id 占位） */
function toOrgItems(
  ids?: string,
  type: 'dept' | 'group' | 'role' | 'user' = 'user',
  names?: OrgNameMap,
) {
  return (ids ?? '')
    .split(',')
    .map((id) => id.trim())
    .filter(Boolean)
    .map((id) => ({ id, name: names?.[type]?.get(id) ?? id, type }));
}

/** 自动处理方式 → wflow 审批方式 */
function toWflowMode(node: SimpleFlowNode): string {
  if (node.autoMode === 'refuse') {
    return 'AUTO_REFUSE';
  }
  if (node.autoMode === 'pass') {
    return 'AUTO_PASS';
  }
  return 'USER';
}

/**
 * 审批人表达式 → wflow 审批规则
 * @description 与 convertApproval 的编译规则一一对应，保证已发布模板再次打开时规则回显正确
 */
function parseAssignExpr(node: SimpleFlowNode, names?: OrgNameMap): {
  assignDept?: { dept: ReturnType<typeof toOrgItems> };
  assignGroup?: ReturnType<typeof toOrgItems>;
  assignRole?: ReturnType<typeof toOrgItems>;
  assignUser?: ReturnType<typeof toOrgItems>;
  leader?: { emptySkip: boolean; level: number };
  leaderTop?: { emptySkip: boolean; level: number; toEnd: boolean };
  rootSelect?: { multiple: boolean };
  ruleType: string;
} {
  // 兼容旧模板：candidateGroups 形式存量的角色审批
  if (node.candidateGroups) {
    return {
      assignRole: toOrgItems(node.candidateGroups, 'role', names),
      ruleType: 'ASSIGN_ROLE',
    };
  }
  // 发起人自选：模型里保留 rootSelect 字段，直接还原（不依赖表达式解析）
  if (node.rootSelect) {
    return { rootSelect: node.rootSelect, ruleType: 'ROOT_SELECT' };
  }
  const expr = node.candidateUsers || node.assignee || '';
  const deptExpr = /deptLeadersOf\(execution,\s*'([^']*)'\)/.exec(expr);
  if (deptExpr) {
    return {
      assignDept: { dept: toOrgItems(deptExpr[1], 'dept', names) },
      ruleType: 'ASSIGN_DEPT',
    };
  }
  const roleExpr = /usersOfRoles\(execution,\s*'([^']*)'\)/.exec(expr);
  if (roleExpr) {
    return {
      assignRole: toOrgItems(roleExpr[1], 'role', names),
      ruleType: 'ASSIGN_ROLE',
    };
  }
  const groupExpr = /usersOfGroups\(execution,\s*'([^']*)'\)/.exec(expr);
  if (groupExpr) {
    return {
      assignGroup: toOrgItems(groupExpr[1], 'group', names),
      ruleType: 'ASSIGN_GROUP',
    };
  }
  // 顺序不可调换：deptLeaders 需在 deptLeader 之前匹配（正则已区分括号，此处仅保持可读）
  const leaderTopExpr = /deptLeaders\(execution,\s*(\d+),\s*(true|false)\)/.exec(expr);
  if (leaderTopExpr) {
    return {
      leaderTop: {
        emptySkip: false,
        level: Number(leaderTopExpr[1]),
        toEnd: leaderTopExpr[2] === 'true',
      },
      ruleType: 'LEADER_TOP',
    };
  }
  const leaderExpr = /deptLeader\(execution,\s*(\d+),\s*(true|false)\)/.exec(expr);
  if (leaderExpr) {
    return {
      leader: { emptySkip: leaderExpr[2] === 'true', level: Number(leaderExpr[1]) },
      ruleType: 'LEADER',
    };
  }
  // 发起人自选：编译产物为 ${rootSelect_<节点id>}，multiple 由模型字段还原
  if (/\$\{rootSelect_/.test(expr)) {
    return {
      rootSelect: node.rootSelect ?? { multiple: false },
      ruleType: 'ROOT_SELECT',
    };
  }
  if (expr.includes('${initiator}')) {
    return { ruleType: 'ROOT_SELF' };
  }
  return { assignUser: toOrgItems(expr, 'user', names), ruleType: 'ASSIGN_USER' };
}

/** approval 节点 → wflow Approval 节点 */
function toWflowApproval(node: SimpleFlowNode, names?: OrgNameMap): WflowNode {
  const parsed = parseAssignExpr(node, names);
  return {
    branchNodes: [],
    id: node.id,
    name: node.name,
    props: {
      assignDept: parsed.assignDept ?? { dept: [] },
      assignGroup: parsed.assignGroup ?? [],
      assignRole: parsed.assignRole ?? [],
      assignUser: parsed.assignUser ?? [],
      leader: parsed.leader ?? { emptySkip: false, level: 1 },
      leaderTop: parsed.leaderTop ?? { emptySkip: false, level: 0, toEnd: false },
      fieldPermissions: node.formPermissions ?? {},
      isHandler: node.handler === true,
      mode: toWflowMode(node),
      needSign: node.needSign === true,
      noUserHandler: {
        assigned: toOrgItems(node.noUserHandler?.assigned, 'user', names),
        type: node.noUserHandler?.type ?? DEFAULT_NO_USER,
      },
      rootSelect: parsed.rootSelect ?? { multiple: false },
      ruleType: parsed.ruleType,
      sameRoot: {
        assigned: toOrgItems(node.sameRoot?.assigned, 'user', names),
        type: node.sameRoot?.type ?? DEFAULT_SAME_ROOT,
      },
      taskMode: {
        type: node.taskMode?.type ?? DEFAULT_TASK_MODE,
      },
      timeout: node.timeout?.enable === true
        ? {
            enable: true,
            time: node.timeout.time ?? 1,
            timeUnit: node.timeout.timeUnit ?? 'M',
            type: node.timeout.type ?? DEFAULT_TIMEOUT_ACTION,
          }
        : { enable: false, time: 1, timeUnit: 'M', type: DEFAULT_TIMEOUT_ACTION },
    },
    type: 'Approval',
  };
}

/** cc 节点 → wflow Cc 节点 */
function toWflowCc(node: SimpleFlowNode, names?: OrgNameMap): WflowNode {
  return {
    branchNodes: [],
    id: node.id,
    name: node.name,
    props: {
      assignRole: [],
      assignUser: toOrgItems(node.ccUsers, 'user', names),
      rootSelect: { multiple: false },
      ruleType: 'ASSIGN_USER',
    },
    type: 'Cc',
  };
}

/** delay 节点 → wflow Delay 节点 */
function toWflowDelay(node: SimpleFlowNode): WflowNode {
  const delay = node.delay ?? { mode: 'DURATION' as const };
  return {
    branchNodes: [],
    id: node.id,
    name: node.name,
    props: {
      dateTime: delay.mode === 'DATETIME' ? (delay.dateTime ?? '') : '',
      duration: delay.mode === 'DURATION' ? (delay.duration ?? 1) : 1,
      mode: delay.mode,
      timeUnit: delay.timeUnit ?? 'H',
    },
    type: 'Delay',
  };
}

/** 分支节点 → wflow Gateway 节点 */
function toWflowGateway(node: SimpleFlowNode, names?: OrgNameMap): WflowNode {
  const isParallel = node.type === 'parallel';
  const branches = node.branches ?? [];
  return {
    branch: branches.map((branch) => toWflowChain(branch.nodes, names)),
    id: `${node.id}_fork`,
    name: node.name,
    props: {
      branch: branches.map((branch) =>
        isParallel
          ? {
              id: branch.id,
              name: branch.name,
              props: {},
              type: 'Parallel',
            }
          : {
              id: branch.id,
              name: branch.name,
              props: toWflowConditionProps(branch),
              type: 'Exclusive',
            },
      ),
      type: isParallel ? 'Parallel' : 'Exclusive',
    },
    type: 'Gateway',
  };
}

/**
 * 分支 → 条件配置（groups / logic / expression）
 * @description 模型里有条件组时回填条件组（可视化编辑继续生效），
 * 否则（旧模型 / 并行分支）回落到「直接表达式」；
 * 手工填写的直接表达式优先于条件组，与 conditionToExpression 的编译顺序一致
 */
function toWflowConditionProps(branch: SimpleBranch): Record<string, any> {
  const groups = cloneConditionGroups(branch.conditionGroups);
  const rawExpression =
    groups.length > 0
      ? (branch.rawExpression ?? '')
      : (branch.rawExpression ?? branch.expression ?? '');
  return {
    expression: rawExpression,
    groups: groups.length > 0 ? groups : [{ conditions: [], logic: true }],
    logic: branch.conditionLogic ?? true,
  };
}

/** 一条链 → wflow 节点数组 */
function toWflowChain(nodes: SimpleFlowNode[], names?: OrgNameMap): WflowNode[] {
  const result: WflowNode[] = [];
  for (const node of nodes) {
    if (node.type === 'cc') {
      result.push(toWflowCc(node, names));
    } else if (node.type === 'approval') {
      result.push(toWflowApproval(node, names));
    } else if (node.type === 'delay') {
      result.push(toWflowDelay(node));
    } else {
      result.push(toWflowGateway(node, names));
    }
  }
  return result;
}

/**
 * SimpleFlowModel → wflow 设计器模型
 * @description 打开已有流程时回填：条件分支优先用 branch.conditionGroups 还原条件组，
 * 仅当模型没有条件组（旧模型）时才把 expression 回填到「直接表达式」；
 * names 用于把审批人/部门/角色 id 补成名称，缺失时仍以 id 占位
 */
export function simpleToWflow(
  model: SimpleFlowModel,
  names?: OrgNameMap,
): WflowNode[] {
  const start: WflowNode = {
    id: 'node_root',
    name: '发起人',
    props: {},
    type: 'Start',
  };
  return [start, ...toWflowChain(model?.nodes ?? [], names)];
}
