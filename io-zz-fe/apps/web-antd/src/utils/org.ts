/**
 * 组织/部门数据工具
 */

/**
 * 将组织/部门 ID 列表统一收敛为纯数字数组
 * @description 后端返回的 dataScopeOrgIds 可能为纯数字数组，
 * 也可能是 [{ id, label }]/[{ value, label }] 等树节点对象形态；
 * TreeSelect 回显与 /role/upsert 提交时均只接受数字 ID，统一在此归一化
 */
export function normalizeOrgIds(
  list?: Array<number | { id?: number; value?: number }>,
): number[] | undefined {
  if (!list?.length) {
    return undefined;
  }
  return list.map((item) =>
    typeof item === 'number' ? item : (item.id ?? item.value ?? 0),
  );
}
