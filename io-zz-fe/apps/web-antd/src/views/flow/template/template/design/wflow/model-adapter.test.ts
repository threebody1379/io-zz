import type { SimpleFlowModel } from '../simple/model';
import type { WflowNode } from './model-adapter';

import { describe, expect, it } from 'vitest';

import { simpleToWflow, wflowToSimple } from './model-adapter';

/** wflow 设计器产物样例（结构与 ProcessNodes.js 的 create() 一致） */
const wflowModel: WflowNode[] = [
  { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
  {
    id: 'n_approval',
    name: '部门经理审批',
    props: {
      assignUser: [{ id: 1001, name: '张三', type: 'user' }],
      mode: 'USER',
      ruleType: 'ASSIGN_USER',
      taskMode: { type: 'OR' },
    },
    type: 'Approval',
  },
  {
    branch: [
      [
        {
          id: 'n_cc',
          name: '抄送财务',
          props: {
            assignUser: [
              { id: 2001, name: '李四', type: 'user' },
              { id: 2002, name: '王五', type: 'user' },
            ],
            ruleType: 'ASSIGN_USER',
          },
          type: 'Cc',
        },
      ],
      [],
    ],
    id: 'n_condition_fork',
    name: '条件分支',
    props: {
      branch: [
        {
          id: 'b_1',
          name: '金额大于100',
          props: {
            groups: [
              {
                conditions: [
                  {
                    compare: 'GT',
                    compareVal: [100],
                    group: 'FORM',
                    symbol: 'amount',
                    type: 'NumberInput',
                  },
                ],
                logic: true,
              },
            ],
            logic: true,
          },
          type: 'Exclusive',
        },
        {
          id: 'b_2',
          name: '默认条件',
          props: { groups: [{ conditions: [], logic: true }], logic: true },
          type: 'Exclusive',
        },
      ],
      type: 'Exclusive',
    },
    type: 'Gateway',
  },
  {
    id: 'n_last',
    name: '总经理审批',
    props: {
      assignRole: [{ id: 'r_1', name: '总经理', type: 'role' }],
      mode: 'USER',
      ruleType: 'ASSIGN_ROLE',
    },
    type: 'Approval',
  },
];

describe('model-adapter', () => {
  it('把 wflow 节点串编译成简易模型', () => {
    const { model, warnings } = wflowToSimple(wflowModel);

    expect(warnings).toEqual([]);
    expect(model).toEqual({
      nodes: [
        {
          assignee: '1001',
          id: 'n_approval',
          name: '部门经理审批',
          type: 'approval',
        },
        {
          branches: [
            {
              // 条件组随模型落库，重新打开时可还原可视化条件
              conditionGroups: [
                {
                  conditions: [
                    {
                      compare: 'GT',
                      compareVal: [100],
                      group: 'FORM',
                      name: [],
                      symbol: 'amount',
                      type: 'NumberInput',
                    },
                  ],
                  logic: true,
                },
              ],
              conditionLogic: true,
              expression: 'amount > 100',
              id: 'b_1',
              name: '金额大于100',
              nodes: [
                {
                  ccUsers: '2001,2002',
                  id: 'n_cc',
                  name: '抄送财务',
                  type: 'cc',
                },
              ],
            },
            {
              conditionLogic: true,
              expression: undefined,
              id: 'b_2',
              name: '默认条件',
              nodes: [],
            },
          ],
          id: 'n_condition',
          name: '条件分支',
          type: 'condition',
        },
        {
          candidateUsers: "${wflowAssignee.usersOfRoles(execution, 'r_1')}",
          id: 'n_last',
          name: '总经理审批',
          type: 'approval',
        },
      ],
      version: 1,
    });
  });

  it('多审批人走候选用户，发起人自己走表达式', () => {
    const { model } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '多人会签',
        props: {
          assignUser: [{ id: 1 }, { id: 2 }],
          mode: 'USER',
          ruleType: 'ASSIGN_USER',
        },
        type: 'Approval',
      },
      {
        id: 'n2',
        name: '发起人确认',
        props: { mode: 'USER', ruleType: 'ROOT_SELF' },
        type: 'Approval',
      },
    ]);

    expect(model.nodes).toEqual([
      {
        candidateUsers: '1,2',
        id: 'n1',
        name: '多人会签',
        type: 'approval',
      },
      {
        assignee: '${initiator}',
        id: 'n2',
        name: '发起人确认',
        type: 'approval',
      },
    ]);
  });

  it('部门主管类规则编译为运行时表达式，交后端 Bean 解析', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '部门主管审批',
        props: {
          leader: { emptySkip: true, level: 2 },
          mode: 'USER',
          ruleType: 'LEADER',
        },
        type: 'Approval',
      },
      {
        id: 'n2',
        name: '逐级主管审批',
        props: {
          leaderTop: { level: 1, toEnd: true },
          mode: 'USER',
          ruleType: 'LEADER_TOP',
        },
        type: 'Approval',
      },
      {
        id: 'n3',
        name: '指定部门主管',
        props: {
          assignDept: { dept: [{ id: 11 }, { id: 12 }] },
          mode: 'USER',
          ruleType: 'ASSIGN_DEPT',
        },
        type: 'Approval',
      },
    ]);

    expect(warnings).toEqual([]);
    expect(model.nodes).toEqual([
      {
        assignee: '${wflowAssignee.deptLeader(execution, 2, true)}',
        id: 'n1',
        name: '部门主管审批',
        type: 'approval',
      },
      {
        candidateUsers: '${wflowAssignee.deptLeaders(execution, 1, true)}',
        id: 'n2',
        name: '逐级主管审批',
        type: 'approval',
      },
      {
        candidateUsers: "${wflowAssignee.deptLeadersOf(execution, '11,12')}",
        id: 'n3',
        name: '指定部门主管',
        type: 'approval',
      },
    ]);
  });

  it('指定部门但未选择部门时给出告警', () => {
    const { warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '指定部门主管',
        props: { assignDept: { dept: [] }, mode: 'USER', ruleType: 'ASSIGN_DEPT' },
        type: 'Approval',
      },
    ]);

    expect(warnings).toHaveLength(1);
    expect(warnings[0]).toContain('未选择部门');
  });

  it('发起人自选编译为 rootSelect 模型，不再告警', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '发起人自选',
        props: { mode: 'USER', rootSelect: { multiple: true }, ruleType: 'ROOT_SELECT' },
        type: 'Approval',
      },
    ]);

    expect(warnings).toEqual([]);
    expect(model.nodes[0]?.rootSelect).toEqual({ multiple: true });
  });

  it('发起人自选能回填为设计器的 ROOT_SELECT 规则', () => {
    const nodes = simpleToWflow({
      nodes: [
        {
          id: 'n1',
          name: '发起人自选',
          rootSelect: { multiple: false },
          type: 'approval',
        },
      ],
      version: 1,
    });

    expect(nodes[1]?.props?.ruleType).toBe('ROOT_SELECT');
    expect(nodes[1]?.props?.rootSelect).toEqual({ multiple: false });
  });

  it('工作组编译为运行时表达式，并能在再次打开时回填', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '工作组审批',
        props: {
          assignGroup: [{ id: '5', name: '财务审核组', type: 'group' }],
          mode: 'USER',
          ruleType: 'ASSIGN_GROUP',
        },
        type: 'Approval',
      },
    ]);

    expect(warnings).toEqual([]);
    expect(model.nodes[0]).toEqual({
      candidateUsers: "${wflowAssignee.usersOfGroups(execution, '5')}",
      id: 'n1',
      name: '工作组审批',
      type: 'approval',
    });

    const nodes = simpleToWflow(model);
    expect(nodes[1]?.props).toMatchObject({
      assignGroup: [{ id: '5', name: '5', type: 'group' }],
      ruleType: 'ASSIGN_GROUP',
    });
  });

  it('未选择工作组时给出告警', () => {
    const { warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '工作组审批',
        props: { assignGroup: [], mode: 'USER', ruleType: 'ASSIGN_GROUP' },
        type: 'Approval',
      },
    ]);

    expect(warnings).toHaveLength(1);
    expect(warnings[0]).toContain('未选择工作组');
  });

  it('审批方式自动通过 / 自动驳回映射为 autoMode，不再告警', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '自动通过',
        props: { mode: 'AUTO_PASS' },
        type: 'Approval',
      },
      {
        id: 'n2',
        name: '自动驳回',
        props: { mode: 'AUTO_REFUSE' },
        type: 'Approval',
      },
    ]);

    expect(warnings).toEqual([]);
    expect(model.nodes).toEqual([
      { autoMode: 'pass', id: 'n1', name: '自动通过', type: 'approval' },
      { autoMode: 'refuse', id: 'n2', name: '自动驳回', type: 'approval' },
    ]);
  });

  it('autoMode 能回填为设计器的审批方式', () => {
    const nodes = simpleToWflow({
      nodes: [
        { autoMode: 'refuse', id: 'n1', name: '自动驳回', type: 'approval' },
        { autoMode: 'pass', id: 'n2', name: '自动通过', type: 'approval' },
      ],
      version: 1,
    });

    expect(nodes[1]?.props?.mode).toBe('AUTO_REFUSE');
    expect(nodes[2]?.props?.mode).toBe('AUTO_PASS');
  });

  it('并行网关编译为 parallel 分支且不带条件', () => {
    const { model } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        branch: [[], []],
        id: 'n_parallel_fork',
        name: '并行分支',
        props: {
          branch: [
            { id: 'p1', name: '并行路径1', props: {}, type: 'Parallel' },
            { id: 'p2', name: '并行路径2', props: {}, type: 'Parallel' },
          ],
          type: 'Parallel',
        },
        type: 'Gateway',
      },
    ]);

    expect(model.nodes).toEqual([
      {
        branches: [
          { expression: undefined, id: 'p1', name: '并行路径1', nodes: [] },
          { expression: undefined, id: 'p2', name: '并行路径2', nodes: [] },
        ],
        id: 'n_parallel',
        name: '并行分支',
        type: 'parallel',
      },
    ]);
  });

  it('单选类表单字段按字符串等值编译条件', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        branch: [[], []],
        id: 'n_gateway',
        name: '条件分支',
        props: {
          branch: [
            {
              id: 'b_1',
              name: '类型为甲',
              props: {
                groups: [
                  {
                    conditions: [
                      {
                        compare: 'EQ',
                        compareVal: ['A'],
                        group: 'FORM',
                        symbol: 'kind',
                        type: 'SelectInput',
                      },
                    ],
                    logic: true,
                  },
                ],
                logic: true,
              },
              type: 'Exclusive',
            },
            {
              id: 'b_2',
              name: '默认条件',
              props: { groups: [{ conditions: [], logic: true }], logic: true },
              type: 'Exclusive',
            },
          ],
          type: 'Exclusive',
        },
        type: 'Gateway',
      },
    ]);

    expect(warnings).toEqual([]);
    expect(model.nodes[0]).toMatchObject({
      branches: [{ expression: "kind == 'A'" }, { expression: undefined }],
      type: 'condition',
    });
  });

  it('非默认的无条件分支给出告警（编译期只认最后一个无条件分支）', () => {
    const { warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        branch: [[], []],
        id: 'n_gateway',
        name: '条件分支',
        props: {
          branch: [
            {
              id: 'b_1',
              name: '条件1',
              props: { groups: [{ conditions: [], logic: true }], logic: true },
              type: 'Exclusive',
            },
            {
              id: 'b_2',
              name: '默认条件',
              props: { groups: [{ conditions: [], logic: true }], logic: true },
              type: 'Exclusive',
            },
          ],
          type: 'Exclusive',
        },
        type: 'Gateway',
      },
    ]);

    expect(warnings).toHaveLength(1);
    expect(warnings[0]).toContain('分支「条件1」未设置条件');
  });

  it('审批策略随模型往返（会签 / 无人处理 / 同人处理 / 限时 / 签字）', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '会签审批',
        props: {
          assignUser: [{ id: '1' }, { id: '2' }],
          mode: 'USER',
          needSign: true,
          noUserHandler: { assigned: [{ id: '9' }], type: 'TO_USER' },
          ruleType: 'ASSIGN_USER',
          sameRoot: { type: 'TO_SKIP' },
          taskMode: { type: 'AND' },
          timeout: { enable: true, time: 2, timeUnit: 'D', type: 'TO_REFUSE' },
        },
        type: 'Approval',
      },
    ]);

    expect(model.nodes[0]).toMatchObject({
      candidateUsers: '1,2',
      needSign: true,
      noUserHandler: { assigned: '9', type: 'TO_USER' },
      sameRoot: { type: 'TO_SKIP' },
      taskMode: { type: 'AND' },
      timeout: { enable: true, time: 2, timeUnit: 'D', type: 'TO_REFUSE' },
    });

    // 会签 / 无人处理 / 限时已由运行时消费；仅签字与同人处理仍未接入，合并成一条提示
    expect(warnings).toHaveLength(1);
    expect(warnings[0]).toContain('审批签字当前不生效');
    expect(warnings[0]).toContain('审批人与发起人相同时「跳过任务」当前由本人审批');
    expect(warnings[0]).not.toContain('多人审批方式');

    const nodes = simpleToWflow(model);
    expect(nodes[1]?.props).toMatchObject({
      needSign: true,
      noUserHandler: {
        assigned: [{ id: '9', name: '9', type: 'user' }],
        type: 'TO_USER',
      },
      sameRoot: { type: 'TO_SKIP' },
      taskMode: { type: 'AND' },
      timeout: { enable: true, time: 2, timeUnit: 'D', type: 'TO_REFUSE' },
    });
  });

  it('审批策略默认值不落库、不告警', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '或签审批',
        props: {
          assignUser: [{ id: '1' }],
          mode: 'USER',
          needSign: false,
          noUserHandler: { assigned: [], type: 'TO_NEXT' },
          ruleType: 'ASSIGN_USER',
          sameRoot: { assigned: [], type: 'TO_SELF' },
          taskMode: { type: 'OR' },
          timeout: { enable: false, time: 1, timeUnit: 'M', type: 'TO_PASS' },
        },
        type: 'Approval',
      },
    ]);

    expect(warnings).toEqual([]);
    expect(model.nodes[0]).toEqual({
      assignee: '1',
      id: 'n1',
      name: '或签审批',
      type: 'approval',
    });

    // 回填时按默认值补齐，设计器面板不会出现空配置
    const nodes = simpleToWflow(model);
    expect(nodes[1]?.props).toMatchObject({
      needSign: false,
      noUserHandler: { assigned: [], type: 'TO_NEXT' },
      sameRoot: { assigned: [], type: 'TO_SELF' },
      taskMode: { type: 'OR' },
      timeout: { enable: false, time: 1, timeUnit: 'M', type: 'TO_PASS' },
    });
  });

  it('单人审批的会签配置归一化为或签，不落库也不告警', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '单人审批',
        props: {
          assignUser: [{ id: '1' }],
          mode: 'USER',
          ruleType: 'ASSIGN_USER',
          taskMode: { type: 'AND' },
        },
        type: 'Approval',
      },
      {
        id: 'n2',
        name: '部门主管审批',
        props: {
          leader: { emptySkip: false, level: 1 },
          mode: 'USER',
          ruleType: 'LEADER',
          taskMode: { type: 'AND' },
        },
        type: 'Approval',
      },
    ]);

    // 单审批人时会签/或签无差异，避免存量模板（默认曾为并行会签）打开即被拦
    expect(warnings).toEqual([]);
    expect(model.nodes[0]?.taskMode).toBeUndefined();
    expect(model.nodes[1]?.taskMode).toBeUndefined();
  });

  it('已下线的自定义通过比例给出告警且不落库', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n1',
        name: '会签审批',
        props: {
          assignUser: [{ id: '1' }, { id: '2' }],
          mode: 'USER',
          ruleType: 'ASSIGN_USER',
          taskMode: { percentage: 60, type: 'CUSTOM' },
        },
        type: 'Approval',
      },
    ]);

    // 会签按全部同意处理，比例配置不再支持：提示显式改选
    expect(model.nodes[0]?.taskMode).toBeUndefined();
    expect(warnings).toHaveLength(1);
    expect(warnings[0]).toContain('自定义通过比例已下线');
  });

  it('办理人节点携带字段权限（只读为默认值不落库）', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n_handler',
        name: '办理人',
        props: {
          assignUser: [{ id: '1', name: '张三', type: 'user' }],
          fieldPermissions: {
            amount: 'EDIT',
            other: 'READONLY',
            remark: 'REQUIRED',
            secret: 'HIDDEN',
          },
          isHandler: true,
          mode: 'USER',
          ruleType: 'ASSIGN_USER',
        },
        type: 'Approval',
      },
    ]);

    expect(warnings).toEqual([]);
    expect(model.nodes[0]).toMatchObject({
      assignee: '1',
      formPermissions: { amount: 'EDIT', remark: 'REQUIRED', secret: 'HIDDEN' },
      handler: true,
    });

    const nodes = simpleToWflow(model);
    expect(nodes[1]?.props).toMatchObject({
      fieldPermissions: { amount: 'EDIT', remark: 'REQUIRED', secret: 'HIDDEN' },
      isHandler: true,
    });
  });

  it('条件分支的条件组随模型落库，并在再次打开时回填', () => {
    const groups = [
      {
        conditions: [
          {
            compare: 'GT',
            compareVal: ['100'],
            group: 'FORM',
            name: ['表单', '金额'],
            symbol: 'amount',
            type: 'NumberInput',
          },
        ],
        logic: true,
      },
      {
        conditions: [
          {
            compare: 'EQ',
            compareVal: ['A'],
            group: 'FORM',
            name: ['表单', '单选框'],
            symbol: 'kind',
            type: 'SelectInput',
          },
        ],
        logic: false,
      },
    ];
    const gateway = {
      branch: [[], []],
      id: 'n_gate',
      name: '条件分支',
      props: {
        branch: [
          {
            id: 'b_1',
            name: '条件1',
            props: { expression: '', groups, logic: false },
            type: 'Exclusive',
          },
          {
            id: 'b_2',
            name: '默认条件',
            props: {
              expression: '',
              groups: [{ conditions: [], logic: true }],
              logic: true,
            },
            type: 'Exclusive',
          },
        ],
        type: 'Exclusive',
      },
      type: 'Gateway',
    };

    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      gateway,
    ]);
    expect(warnings).toEqual([]);

    const branch = model.nodes[0]?.branches?.[0];
    // 结构化条件落库 + 编译产物保留（供 BPMN 编译与流程摘要）
    expect(branch?.conditionGroups).toEqual(groups);
    expect(branch?.conditionLogic).toBe(false);
    expect(branch?.expression).toBe(`amount > 100 || kind == 'A'`);
    expect(branch?.rawExpression).toBeUndefined();

    // 再次打开：条件组回填，直接表达式清空（否则编辑条件组不会生效）
    const nodes = simpleToWflow(model);
    const head = (nodes[1]?.props as any).branch[0];
    expect(head.props.groups).toEqual(groups);
    expect(head.props.expression).toBe('');
    expect(head.props.logic).toBe(false);
  });

  it('手工填写的直接表达式优先于条件组，并随模型往返', () => {
    const { model } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        branch: [[], []],
        id: 'n_gate',
        name: '条件分支',
        props: {
          branch: [
            {
              id: 'b_1',
              name: '条件1',
              props: {
                expression: 'amount > 500',
                groups: [{ conditions: [], logic: true }],
                logic: true,
              },
              type: 'Exclusive',
            },
            {
              id: 'b_2',
              name: '默认条件',
              props: {
                expression: '',
                groups: [{ conditions: [], logic: true }],
                logic: true,
              },
              type: 'Exclusive',
            },
          ],
          type: 'Exclusive',
        },
        type: 'Gateway',
      },
    ]);

    expect(model.nodes[0]?.branches?.[0]?.rawExpression).toBe('amount > 500');
    expect(model.nodes[0]?.branches?.[0]?.conditionGroups).toBeUndefined();

    const nodes = simpleToWflow(model);
    const head = (nodes[1]?.props as any).branch[0];
    expect(head.props.expression).toBe('amount > 500');
  });

  it('旧模型（只有 expression）回填到直接表达式', () => {
    const nodes = simpleToWflow({
      nodes: [
        {
          branches: [
            { expression: 'amount > 100', id: 'b_1', name: '条件1', nodes: [] },
            { id: 'b_2', name: '默认条件', nodes: [] },
          ],
          id: 'n_gate',
          name: '条件分支',
          type: 'condition',
        },
      ],
      version: 1,
    });

    const head = (nodes[1]?.props as any).branch[0];
    expect(head.props.expression).toBe('amount > 100');
    expect(head.props.groups).toEqual([{ conditions: [], logic: true }]);
  });

  it('延迟器按固定时长 / 固定时间编译到简易模型', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n_delay',
        name: '等待2小时',
        props: { duration: 2, mode: 'DURATION', timeUnit: 'H' },
        type: 'Delay',
      },
      {
        id: 'n_delay_at',
        name: '等到指定时间',
        props: { dateTime: '2026-12-01T09:00:00', mode: 'DATETIME' },
        type: 'Delay',
      },
    ]);

    expect(warnings).toEqual([]);
    expect(model.nodes).toEqual([
      {
        delay: { duration: 2, mode: 'DURATION', timeUnit: 'H' },
        id: 'n_delay',
        name: '等待2小时',
        type: 'delay',
      },
      {
        delay: { dateTime: '2026-12-01T09:00:00', mode: 'DATETIME' },
        id: 'n_delay_at',
        name: '等到指定时间',
        type: 'delay',
      },
    ]);
  });

  it('延迟器未设置时间时告警并按 1 小时兜底', () => {
    const { model, warnings } = wflowToSimple([
      { id: 'node_root', name: '发起人', props: {}, type: 'Start' },
      {
        id: 'n_delay',
        name: '延迟器',
        props: { mode: 'DATETIME' },
        type: 'Delay',
      },
    ]);

    expect(warnings).toHaveLength(1);
    expect(model.nodes[0]?.delay).toEqual({
      duration: 1,
      mode: 'DURATION',
      timeUnit: 'H',
    });
  });

  it('简易模型的延迟节点能回填为设计器 Delay 节点', () => {
    const nodes = simpleToWflow({
      nodes: [
        {
          delay: { duration: 3, mode: 'DURATION', timeUnit: 'D' },
          id: 'n1',
          name: '延迟器',
          type: 'delay',
        },
      ],
      version: 1,
    });

    expect(nodes[1]?.type).toBe('Delay');
    expect(nodes[1]?.props).toMatchObject({
      duration: 3,
      mode: 'DURATION',
      timeUnit: 'D',
    });
  });

  it('简易模型可以回填成 wflow 节点串', () => {
    const simple: SimpleFlowModel = {
      nodes: [
        { assignee: '1001', id: 'n1', name: '审批人', type: 'approval' },
        { ccUsers: '2001', id: 'n2', name: '抄送人', type: 'cc' },
        {
          branches: [
            { expression: 'a > 1', id: 'b1', name: '条件1', nodes: [] },
            { id: 'b2', name: '条件2', nodes: [] },
          ],
          id: 'n3',
          name: '条件分支',
          type: 'condition',
        },
      ],
      version: 1,
    };

    const nodes = simpleToWflow(simple);

    expect(nodes.map((node) => node.type)).toEqual([
      'Start',
      'Approval',
      'Cc',
      'Gateway',
    ]);
    expect(nodes[1]?.props?.assignUser).toEqual([
      { id: '1001', name: '1001', type: 'user' },
    ]);
    expect(nodes[3]?.props?.type).toBe('Exclusive');
    expect(nodes[3]?.branch).toHaveLength(2);
  });
});
