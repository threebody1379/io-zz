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
