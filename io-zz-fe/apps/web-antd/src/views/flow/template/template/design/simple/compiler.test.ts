// @vitest-environment happy-dom
import type { SimpleFlowModel } from './model';

import * as bpmnModdle from 'bpmn-moddle';
import { describe, expect, it } from 'vitest';

import flowableDescriptor from '../flowable.json';
import {
  compileSimpleModel,
  parseSimpleModel,
  stripSimpleModel,
} from './compiler';

/**
 * bpmn-moddle 10 只发布了 schema 类型，没有导出 BpmnModdle 类的声明，这里补一个最小可用签名
 */
type BpmnModdleCtor = new (packages: Record<string, unknown>) => {
  fromXML: (
    xml: string,
  ) => Promise<{ rootElement: unknown; warnings: unknown[] }>;
};

function parseWithModdle(xml: string) {
  const moddle = new (bpmnModdle as unknown as { BpmnModdle: BpmnModdleCtor })
    .BpmnModdle({ flowable: flowableDescriptor });
  return moddle.fromXML(xml);
}

/**
 * 解析 XML 并断言结构合法
 * @description jsdom 的 DOMParser 对 CDATA 支持不完整，先剔除 CDATA 片段再做结构校验
 */
function parseXml(xml: string): Document {
  const withoutCdata = xml.replaceAll(/<!\[CDATA\[[\s\S]*?]]>/g, '');
  const doc = new DOMParser().parseFromString(withoutCdata, 'application/xml');
  expect(doc.querySelector('parsererror')).toBeNull();
  return doc;
}

const model: SimpleFlowModel = {
  version: 1,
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
          name: '条件1',
          nodes: [
            { ccUsers: '2001,2002', id: 'n_cc', name: '抄送财务', type: 'cc' },
          ],
        },
        { id: 'b_2', name: '条件2', nodes: [] },
      ],
      id: 'n_condition',
      name: '条件分支',
      type: 'condition',
    },
    {
      candidateUsers: '3001',
      id: 'n_last',
      name: '总经理审批',
      type: 'approval',
    },
  ],
};

describe('compiler', () => {
  it('编译出结构完整的 BPMN XML', () => {
    const xml = compileSimpleModel(model, {
      processId: 'p_demo',
      processName: '报销流程',
    });

    const doc = parseXml(xml);
    const ids = [...doc.getElementsByTagName('*')].map((el) =>
      el.getAttribute('id'),
    );

    expect(ids).toContain('startEvent1');
    expect(ids).toContain('endEvent1');
    expect(ids).toContain('n_approval');
    expect(ids).toContain('n_condition_split');
    expect(ids).toContain('n_condition_join');
    expect(ids).toContain('n_cc');

    // 抄送人写入 Flowable 扩展字段，后端据此生成「抄送我的」记录
    expect(xml).toContain(
      '<flowable:field name="ccUsers" stringValue="2001,2002" />',
    );

    // 条件表达式保留在 CDATA 中
    expect(xml).toContain('${amount > 100}');

    // 每条连线都必须有对应的 DI，否则画布上连线不可见
    // 注：jsdom 对 XML 命名空间查询支持不完整，这里用正则计数
    const flowCount = doc.getElementsByTagName('sequenceFlow').length;
    const edgeCount = (xml.match(/<bpmndi:BPMNEdge\b/g) ?? []).length;
    expect(flowCount).toBeGreaterThan(0);
    expect(edgeCount).toBe(flowCount);
  });

  it('模型可以从 documentation 无损还原', () => {
    const xml = compileSimpleModel(model, {
      processId: 'p_demo',
      processName: '报销流程',
    });
    expect(parseSimpleModel(xml)).toEqual(model);
  });

  it('strip 后不再能还原出模型', () => {
    const xml = compileSimpleModel(model, {
      processId: 'p_demo',
      processName: '报销流程',
    });
    expect(parseSimpleModel(stripSimpleModel(xml))).toBeNull();
  });

  it('能被 bpmn-moddle 正常解析（Flowable 属性无告警）', async () => {
    const xml = compileSimpleModel(model, {
      processId: 'p_demo',
      processName: '报销流程',
    });
    const { rootElement, warnings } = await parseWithModdle(xml);
    expect(rootElement).toBeTruthy();
    expect(warnings).toEqual([]);
  });

  it('自动通过 / 自动驳回不依赖 Java Bean，自动驳回为终止结束事件', async () => {
    const autoModel: SimpleFlowModel = {
      nodes: [
        { autoMode: 'pass', id: 'n_auto_pass', name: '自动通过', type: 'approval' },
        {
          autoMode: 'refuse',
          id: 'n_auto_refuse',
          name: '自动驳回',
          type: 'approval',
        },
      ],
      version: 1,
    };
    const xml = compileSimpleModel(autoModel, {
      processId: 'p_auto',
      processName: '自动审批',
    });

    const doc = parseXml(xml);
    // 无人审批，不能产生等待人工的用户任务
    expect(doc.getElementsByTagName('userTask').length).toBe(0);
    // 自动通过：空表达式服务任务（不依赖 Bean）
    expect(xml).toContain('flowable:expression="${execution}"');
    // 自动驳回：写标记变量 + 终止结束事件
    expect(xml).toContain("execution.setVariable('wflowAutoResult','REFUSE')");
    expect(xml).toContain('<terminateEventDefinition />');
    // 终止节点不能有出线，也不再补主结束节点
    expect(xml).not.toContain('endEvent1');
    expect(xml).not.toContain('wflowAutoApprove');

    // 部署语义仍要合法
    const { warnings } = await parseWithModdle(xml);
    expect(warnings).toEqual([]);
  });

  it('条件分支的默认分支编译为网关 default 流出线', () => {
    const xml = compileSimpleModel(model, {
      processId: 'p_demo',
      processName: '报销流程',
    });
    const doc = parseXml(xml);
    const gateway = doc.querySelector('exclusiveGateway[id="n_condition_split"]');
    const defaultFlow = gateway?.getAttribute('default');
    expect(defaultFlow).toBeTruthy();

    const flow = [...doc.getElementsByTagName('sequenceFlow')].find(
      (el) => el.getAttribute('id') === defaultFlow,
    );
    // 默认分支（条件2，空链）直连汇聚网关，且不携带条件表达式
    expect(flow?.getAttribute('name')).toBe('条件2');
    expect(flow?.getAttribute('targetRef')).toBe('n_condition_join');
    expect(flow?.querySelector('conditionExpression')).toBeNull();
  });

  it('分支内自动驳回不再连汇聚网关（终止结束事件不能有出线）', async () => {
    const xml = compileSimpleModel(
      {
        nodes: [
          {
            branches: [
              {
                expression: 'amount > 100',
                id: 'b_1',
                name: '条件1',
                nodes: [
                  {
                    autoMode: 'refuse',
                    id: 'n_refuse',
                    name: '自动驳回',
                    type: 'approval',
                  },
                ],
              },
              {
                id: 'b_2',
                name: '默认条件',
                nodes: [
                  { assignee: '1', id: 'n_ok', name: '经理审批', type: 'approval' },
                ],
              },
            ],
            id: 'n_gate',
            name: '条件分支',
            type: 'condition',
          },
        ],
        version: 1,
      },
      { processId: 'p_branch_refuse', processName: '驳回流程' },
    );

    const doc = parseXml(xml);
    const sources = [...doc.getElementsByTagName('sequenceFlow')].map((el) =>
      el.getAttribute('sourceRef'),
    );
    expect(sources).not.toContain('n_refuse');
    // 另一分支正常落到汇聚网关
    expect(sources).toContain('n_ok');
    expect(xml).toContain('id="n_gate_join"');

    const { warnings } = await parseWithModdle(xml);
    expect(warnings).toEqual([]);
  });

  it('全部分支都以自动驳回收尾时不再生成汇聚网关与主结束节点', () => {
    const xml = compileSimpleModel(
      {
        nodes: [
          {
            branches: [
              { id: 'b_1', name: '条件1', nodes: [{ autoMode: 'refuse', id: 'n_r1', name: '驳回1', type: 'approval' }] },
              { id: 'b_2', name: '默认条件', nodes: [{ autoMode: 'refuse', id: 'n_r2', name: '驳回2', type: 'approval' }] },
            ],
            id: 'n_gate',
            name: '条件分支',
            type: 'condition',
          },
          { assignee: '1', id: 'n_after', name: '后续审批', type: 'approval' },
        ],
        version: 1,
      },
      { processId: 'p_all_refuse', processName: '全驳回流程' },
    );

    // 汇聚网关与后续节点均不可达，不再生成
    expect(xml).not.toContain('n_gate_join');
    expect(xml).not.toContain('n_after');
    expect(xml).not.toContain('endEvent1');
  });

  it('办理人节点的字段权限写入 flowable:field', async () => {
    const xml = compileSimpleModel(
      {
        nodes: [
          {
            assignee: '1',
            formPermissions: { amount: 'EDIT', remark: 'REQUIRED' },
            handler: true,
            id: 'n_handler',
            name: '办理人',
            type: 'approval',
          },
        ],
        version: 1,
      },
      { processId: 'p_handler', processName: '办理流程' },
    );

    expect(xml).toContain('flowable:field name="formPermissions"');
    expect(xml).toContain('&quot;amount&quot;:&quot;EDIT&quot;');

    const { warnings } = await parseWithModdle(xml);
    expect(warnings).toEqual([]);
  });

  it('审批策略写入 approvalPolicy 扩展字段，默认值不写', async () => {
    const xml = compileSimpleModel(
      {
        nodes: [
          {
            assignee: '1',
            id: 'n_policy',
            name: '会签审批',
            needSign: true,
            noUserHandler: { assigned: '9', type: 'TO_USER' },
            sameRoot: { type: 'TO_SKIP' },
            taskMode: { type: 'AND' },
            timeout: { enable: true, time: 2, timeUnit: 'D', type: 'TO_REFUSE' },
            type: 'approval',
          },
          { assignee: '2', id: 'n_plain', name: '或签审批', type: 'approval' },
        ],
        version: 1,
      },
      { processId: 'p_policy', processName: '策略流程' },
    );

    expect(xml).toContain('flowable:field name="approvalPolicy"');
    expect(xml).toContain('&quot;taskMode&quot;:{&quot;type&quot;:&quot;AND&quot;}');
    expect(xml).toContain('&quot;noUserHandler&quot;:{&quot;assigned&quot;:&quot;9&quot;');
    expect(xml).toContain('&quot;timeUnit&quot;:&quot;D&quot;');

    // 默认策略（或签 / 无需签字 / 自动通过 / 本人审批 / 不限时）不产生扩展元素
    const doc = parseXml(xml);
    const plain = [...doc.getElementsByTagName('userTask')].find(
      (el) => el.getAttribute('id') === 'n_plain',
    );
    expect(plain).toBeTruthy();
    expect(plain?.getElementsByTagName('extensionElements').length).toBe(0);

    const { warnings } = await parseWithModdle(xml);
    expect(warnings).toEqual([]);
  });

  it('条件组随模型内嵌到 BPMN，还原后仍可回填设计器', () => {
    const conditionGroups = [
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
    ];
    const model: SimpleFlowModel = {
      nodes: [
        {
          branches: [
            {
              conditionGroups,
              conditionLogic: true,
              expression: 'amount > 100',
              id: 'b_1',
              name: '条件1',
              nodes: [],
            },
            { id: 'b_2', name: '默认条件', nodes: [] },
          ],
          id: 'n_gate',
          name: '条件分支',
          type: 'condition',
        },
      ],
      version: 1,
    };

    const xml = compileSimpleModel(model, {
      processId: 'p_cond',
      processName: '条件流程',
    });
    // 条件表达式进 BPMN，结构化条件进 documentation 内嵌模型
    expect(xml).toContain('amount > 100');
    expect(
      parseSimpleModel(xml)?.nodes[0]?.branches?.[0]?.conditionGroups,
    ).toEqual(conditionGroups);
  });

  it('延迟器编译为定时器中间捕获事件（固定时长 / 固定时间）', async () => {
    const delayModel: SimpleFlowModel = {
      nodes: [
        {
          delay: { duration: 2, mode: 'DURATION', timeUnit: 'H' },
          id: 'n_wait',
          name: '等待2小时',
          type: 'delay',
        },
        {
          delay: { dateTime: '2026-12-01T09:00:00', mode: 'DATETIME' },
          id: 'n_wait_at',
          name: '等指定时间',
          type: 'delay',
        },
      ],
      version: 1,
    };
    const xml = compileSimpleModel(delayModel, {
      processId: 'p_delay',
      processName: '延迟流程',
    });

    expect(xml).toContain(
      '<intermediateCatchEvent id="n_wait" name="等待2小时">',
    );
    expect(xml).toContain('<timeDuration>PT2H</timeDuration>');
    expect(xml).toContain('<timeDate>2026-12-01T09:00:00</timeDate>');
    // 延迟节点不产生人工任务
    const doc = parseXml(xml);
    expect(doc.querySelectorAll('userTask').length).toBe(0);

    const { warnings } = await parseWithModdle(xml);
    expect(warnings).toEqual([]);
  });

  it('空模型也能编译出合法流程', () => {
    const xml = compileSimpleModel(
      { nodes: [], version: 1 },
      { processId: 'p_empty', processName: '空流程' },
    );
    const doc = parseXml(xml);
    // 发起人 → 结束，只有一条连线
    expect(doc.getElementsByTagName('sequenceFlow').length).toBe(1);
  });
});
