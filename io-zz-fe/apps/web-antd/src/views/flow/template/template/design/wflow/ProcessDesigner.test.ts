import { describe, expect, it } from 'vitest';

import { wflowToSimple } from './model-adapter';
// 上游流程设计器为 JS 源码（无类型声明），这里只做注册表与结构断言
// @ts-expect-error 上游 ProcessNodes.js 未提供类型声明
import nodeType, {
  NodeComponentConfigs,
  // @ts-expect-error 同上
  NodeComponents,
} from './process/ProcessNodes.js';

/**
 * 移植后的契约测试
 * @description 节点/配置组件由 import.meta.glob 自动收集，路径或文件名变动会导致画布空白，
 * 这里锁定注册表；同时校验设计器默认创建的节点能被模型适配器识别
 */
describe('wflow 流程设计器', () => {
  it('节点组件与配置面板均已注册', () => {
    expect(Object.keys(NodeComponents).sort()).toEqual([
      'Approval',
      'Cc',
      'Delay',
      'Exclusive',
      'Gateway',
      'Parallel',
      'Start',
    ]);
    expect(Object.keys(NodeComponentConfigs).sort()).toEqual([
      'Approval',
      'Cc',
      'Delay',
      'Exclusive',
      'Parallel',
      'Start',
    ]);
  });

  it('延迟器默认按固定时长 1 小时创建，且能编译为简易模型', () => {
    const delay = nodeType.Delay.create();

    expect(delay.props).toMatchObject({
      duration: 1,
      mode: 'DURATION',
      timeUnit: 'H',
    });

    const { model, warnings } = wflowToSimple([
      nodeType.Start.create(),
      delay,
    ]);
    expect(warnings).toEqual([]);
    expect(model.nodes).toEqual([
      {
        delay: { duration: 1, mode: 'DURATION', timeUnit: 'H' },
        id: delay.id,
        name: '延迟器',
        type: 'delay',
      },
    ]);
  });

  it('并行分支头点击后能打开配置面板（不再提示无配置项）', () => {
    const gateway = nodeType.Parallel.create();
    const heads = gateway.props.branch;

    expect(heads.map((head: { type: string }) => head.type)).toEqual([
      'Parallel',
      'Parallel',
    ]);
    heads.forEach((head: { type: string }) => {
      expect(NodeComponentConfigs[head.type]).toBeDefined();
    });
  });

  it('设计器新建的审批/条件节点能被适配成简易模型', () => {
    const nodes = [
      nodeType.Start.create(),
      nodeType.Approval.create(),
      nodeType.Exclusive.create(),
    ];

    const { model, warnings } = wflowToSimple(nodes);

    // 发起人不进入模型；默认审批人未设置会给出告警
    expect(model.nodes.map((node) => node.type)).toEqual([
      'approval',
      'condition',
    ]);
    expect(warnings.some((item) => item.includes('未指定审批人'))).toBe(true);
  });

  it('条件网关默认带两条分支，且默认条件无表达式', () => {
    const gateway = nodeType.Exclusive.create();
    const { model } = wflowToSimple([nodeType.Start.create(), gateway]);

    const condition = model.nodes[0];
    expect(condition?.type).toBe('condition');
    expect(condition?.branches).toHaveLength(2);
    expect(condition?.branches?.[0]?.expression).toBeUndefined();
    expect(condition?.branches?.[1]?.expression).toBeUndefined();
  });
});
