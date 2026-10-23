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
      taskMode: { percentage: 100, type: 'AND' },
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
