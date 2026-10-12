import type { WebOption } from '../../../common';

/**
 * 智能体类型私有配置（AgentDsl.config）的定义
 * @description 后端 /agent-dsl/web-options 的 types[].ext 会下发每种类型的配置定义，形如：
 *   { "configClass": "ReActConfig", "fields": [{ "name": "systemPrompt", "type": "String" }] }
 *   { "configClass": "LoopConfig", "fields": [{ "name": "mode", "type": "Mode", "values": ["COUNT", "ARRAY"] }] }
 * 各类型字段差异很大，故前端按类型拆分子模块：dsl/<type>.ts 存放该类型的配置结构与字段元信息，
 * 后续每新增一种 agent 类型，只需新增一个同名子模块并在 index.ts 中 re-export。
 */

/** 单个配置字段定义（web-options ext.fields 项） */
export interface AgentDslConfigField {
  /** 字段名，即 config JSON 的 key */
  name: string;
  /**
   * 字段类型：基础类型为 Java 类型名（String / Integer / BigDecimal / Boolean / Map / List），
   * 枚举类型为其后端枚举类名（如 Mode、MergeStrategy）
   */
  type: string;
  /** 枚举可选值（仅枚举字段下发） */
  values?: string[];
}

/** 智能体类型的配置定义（web-options types[].ext） */
export interface AgentDslTypeExt {
  /** 后端配置类名，如 ReActConfig */
  configClass?: string;
  /** 该类型支持的配置字段 */
  fields?: AgentDslConfigField[];
}

/** 解析 web-options 类型项的 ext 为结构化类型定义（ext 缺失时返回空定义） */
export function parseAgentDslTypeExt(option?: WebOption): AgentDslTypeExt {
  const ext = option?.ext as AgentDslTypeExt | null | undefined;
  if (!ext) {
    return {};
  }
  return {
    configClass: ext.configClass,
    fields: Array.isArray(ext.fields) ? ext.fields : [],
  };
}
