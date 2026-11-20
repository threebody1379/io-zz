<script setup lang="ts">
/**
 * 流程表单动态渲染组件
 * @description 按表单设计器产物（FormItem[]）渲染 Ant Design Vue 表单：
 * - 编辑模式：渲染表单控件，暴露 validate()/getValues() 供父级提交；
 * - 只读模式：渲染为信息展示网格（详情页用），不渲染控件；
 * - 条目类型覆盖设计器白名单（input/textarea/number/amount/password/date/datetime/time/
 *   select/radio/checkbox/switch/rate/slider/cascader/region/map/user-picker/org-picker），
 *   divider 等非输入项跳过绑定，其余未知类型兜底为单行文本。
 * - region 复用通用组件 RegionPicker（Cascader 级联）、map 复用通用组件 MapPicker（高德选点）。
 */
import type { RuleObject } from 'ant-design-vue/es/form';

import type { FormFieldPermission, FormItem, MdmOrgTreeNode } from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Cascader,
  Checkbox,
  CheckboxGroup,
  DatePicker,
  Form,
  Input,
  InputNumber,
  Radio,
  RadioGroup,
  Rate,
  Select,
  Slider,
  Switch,
  TimePicker,
  TreeSelect,
} from 'ant-design-vue';

import { getMdmOrgTreeApi, getAccountPageApi } from '#/api';
import MapPicker from '#/components/map-picker/MapPicker.vue';
import RegionPicker from '#/components/region-picker/RegionPicker.vue';
import type { MapPoint, RegionValue } from '#/components/region-picker/RegionPicker.vue';

/** 下拉选项（统一 label/value 结构） */
interface OptionItem {
  label: string;
  value: any;
}

const props = defineProps<{
  /** 表单条目（/form/detail 的 items） */
  items?: FormItem[];
  /**
   * 字段权限（办理人节点）：EDIT/REQUIRED 可编辑、HIDDEN 隐藏、其余只读
   * @description 不传时按普通表单渲染（发起申请用），传空对象时全部只读
   */
  permissions?: null | Record<string, FormFieldPermission>;
  /** 只读模式：渲染为信息展示 */
  readonly?: boolean;
  /** 表单值：只读模式展示用；编辑模式作为初始值（办理人回填当前表单快照） */
  value?: null | Record<string, unknown>;
}>();

/**
 * 字段权限判定
 * @description 未传 permissions 视为普通表单（发起申请）全部可编辑；
 * 传了权限（办理人节点）时，未出现的字段默认只读
 */
function permissionOf(code?: string): FormFieldPermission {
  if (!props.permissions) {
    return 'EDIT';
  }
  return (code ? props.permissions[code] : undefined) ?? 'READONLY';
}

/** 编辑模式下的可见条目：隐藏字段不渲染 */
const visibleItems = computed(() =>
  inputItems.value.filter((item) => permissionOf(item.code) !== 'HIDDEN'),
);

/** 编辑模式下字段是否禁用（只读 / 隐藏） */
function fieldReadonly(item: FormItem): boolean {
  return permissionOf(item.code) === 'READONLY';
}

/** 编辑模式表单值模型：key 为条目编码 */
const model = reactive<Record<string, any>>({});
const formRef = ref();

/** 可绑定的输入项（过滤无编码条目与分割线） */
const inputItems = computed(() =>
  (props.items ?? []).filter((item) => !!item.code && item.type !== 'divider'),
);

/** 是否需要加载用户/组织候选项 */
const needUserPicker = computed(() =>
  (props.items ?? []).some((item) => item.type === 'user-picker'),
);
const needOrgPicker = computed(() =>
  (props.items ?? []).some((item) => item.type === 'org-picker'),
);

/** user-picker / org-picker 候选项（加载失败不阻塞表单） */
const userOptions = ref<OptionItem[]>([]);
const orgTreeData = ref<OptionItem[]>([]);
const pickerLoading = ref(false);

/** 条目额外属性（组件 props / 默认值 / 校验 / 选项） */
function propsOf(item: FormItem): Record<string, any> {
  return (item.props ?? {}) as Record<string, any>;
}

/** 占位提示（优先设计器配置，特殊类型给默认说明） */
function placeholderOf(item: FormItem): string {
  const configured = propsOf(item).placeholder;
  if (typeof configured === 'string' && configured) {
    return configured;
  }
  if (item.type === 'color-picker') {
    return '请输入颜色值，如 #1677ff';
  }
  if (item.type === 'upload') {
    return '请输入附件地址（URL）';
  }
  return `请输入${item.name || ''}`;
}

/**
 * 选项归一化：设计器 options 可能是 [{label,value}]、[{value}]、字符串数组或 {value:label} 映射
 */
function optionsOf(item: FormItem): OptionItem[] {
  const raw = propsOf(item).options;
  if (!raw) {
    return [];
  }
  if (Array.isArray(raw)) {
    return raw.map((opt: any) => {
      if (opt && typeof opt === 'object') {
        const value = opt.value ?? opt.label ?? opt.name;
        return { label: String(opt.label ?? opt.name ?? value ?? ''), value };
      }
      return { label: String(opt), value: opt };
    });
  }
  if (typeof raw === 'object') {
    return Object.entries(raw as Record<string, unknown>).map(
      ([value, label]) => ({ label: String(label), value }),
    );
  }
  return [];
}

/** 选项值 → 展示文本（查不到回退原值） */
function optionLabelOf(item: FormItem, value: unknown): string {
  const hit = optionsOf(item).find((opt) => opt.value === value);
  return hit ? hit.label : String(value);
}

/** 表单设计器校验规则 → antd 规则（仅映射常用项；RuleObject 为联合类型，内部用 Record 装配后强转） */
function rulesOf(item: FormItem): RuleObject[] {
  const rules = designRulesOf(item);
  // 办理人字段权限为「必填」时追加必填校验
  if (permissionOf(item.code) === 'REQUIRED') {
    rules.push({
      message: `${item.name || '该项'}不能为空`,
      required: true,
    } as RuleObject);
  }
  return rules;
}

/** 设计态配置的校验规则 */
function designRulesOf(item: FormItem): RuleObject[] {
  const raw = propsOf(item).validate;
  if (!Array.isArray(raw) || raw.length === 0) {
    return [];
  }
  return raw
    .map((rule: any) => {
      if (!rule || typeof rule !== 'object') {
        return null;
      }
      const mapped: Record<string, any> = {};
      if (rule.required !== undefined) {
        mapped.required = Boolean(rule.required);
      }
      if (rule.message) {
        mapped.message = String(rule.message);
      }
      if (rule.trigger) {
        mapped.trigger = Array.isArray(rule.trigger)
          ? rule.trigger.map(String)
          : [String(rule.trigger)];
      }
      if (rule.type) {
        mapped.type = String(rule.type);
      }
      if (rule.min !== undefined) {
        mapped.min = Number(rule.min);
      }
      if (rule.max !== undefined) {
        mapped.max = Number(rule.max);
      }
      if (rule.pattern) {
        mapped.pattern = toRegExp(rule.pattern);
      }
      return mapped as RuleObject;
    })
    .filter(Boolean) as RuleObject[];
}

/** 字符串正则（/xxx/flags 形式）→ RegExp，其余忽略 */
function toRegExp(pattern: unknown): RegExp | undefined {
  if (pattern instanceof RegExp) {
    return pattern;
  }
  if (typeof pattern !== 'string') {
    return undefined;
  }
  const matched = /^\/(.*)\/([gimsuy]*)$/s.exec(pattern.trim());
  if (!matched) {
    return undefined;
  }
  return new RegExp(matched[1] ?? '', matched[2] ?? '');
}

/** 只读展示：值 → 文本（布尔/多选/级联/对象兜底） */
function displayValue(item: FormItem, value: unknown): string {
  if (value === undefined || value === null || value === '') {
    return '-';
  }
  // 省市区：省/市/区(县)/镇 名称拼接
  if (item.type === 'region') {
    const region = value as RegionValue;
    const parts = [
      region.province,
      region.city,
      region.district,
      region.town,
    ].filter((part): part is string => !!part);
    return parts.length ? parts.join(' / ') : '-';
  }
  // 地图：POI 名称/地址 + 经纬度
  if (item.type === 'map') {
    const point = value as MapPoint;
    const label = point.poiName || point.address || '';
    const coordinate =
      point.longitude != null && point.latitude != null
        ? `${point.longitude}, ${point.latitude}`
        : '';
    if (!label && !coordinate) {
      return '-';
    }
    return [label, coordinate].filter(Boolean).join(' ');
  }
  if (Array.isArray(value)) {
    if (value.length === 0) {
      return '-';
    }
    // 级联选择为二维数组：每层路径用 / 连接
    return value
      .map((entry) =>
        Array.isArray(entry) ? entry.join('/') : optionLabelOf(item, entry),
      )
      .join('、');
  }
  if (typeof value === 'boolean') {
    return value ? '是' : '否';
  }
  if (typeof value === 'object') {
    return JSON.stringify(value);
  }
  return optionLabelOf(item, value);
}

/** 组织树 → TreeSelect 数据结构 */
function toTreeSelectData(nodes: MdmOrgTreeNode[]): OptionItem[] {
  return (nodes ?? []).map((node) => ({
    label: node.name ?? '',
    title: node.name ?? '',
    value: node.id,
    children: node.children?.length ? toTreeSelectData(node.children) : undefined,
  })) as OptionItem[];
}

/** 初始化/切换表单时重置值：优先已填表单快照，其次设计器默认值 */
watch(
  [() => props.items, () => props.value],
  ([items, currentValue]) => {
    // 动态 delete 会被 oxlint(no-dynamic-delete) 拦截且触发 V8 字典模式，这里置空兜底：
    // 旧表单残留键值为 undefined，JSON 序列化时自动丢弃，不影响提交
    Object.keys(model).forEach((key) => {
      model[key] = undefined;
    });
    (items ?? []).forEach((item) => {
      if (!item.code || item.type === 'divider') {
        return;
      }
      const filled = currentValue?.[item.code];
      if (filled !== undefined) {
        model[item.code] = filled;
        return;
      }
      const defaultValue = propsOf(item).value;
      model[item.code] = defaultValue === undefined ? undefined : defaultValue;
    });
  },
  { immediate: true },
);

/** 按需加载用户/组织候选项（编辑与只读均需要：只读用于值 → 名称展示） */
watch(
  [needUserPicker, needOrgPicker],
  async ([needUser, needOrg]) => {
    if (!needUser && !needOrg) {
      return;
    }
    pickerLoading.value = true;
    try {
      const tasks: Promise<void>[] = [];
      if (needUser) {
        tasks.push(
          getAccountPageApi({ page: 1, pageSize: 100 })
            .then((pageData) => {
              userOptions.value = (pageData.records ?? []).map((user) => ({
                label: user.nickName || user.accountName,
                value: user.id,
              }));
            })
            .catch(() => {
              // 候选加载失败不阻塞表单，退化为手动输入 ID
            }),
        );
      }
      if (needOrg) {
        tasks.push(
          getMdmOrgTreeApi()
            .then((tree) => {
              orgTreeData.value = toTreeSelectData(tree ?? []);
            })
            .catch(() => {
              // 同上
            }),
        );
      }
      await Promise.all(tasks);
    } finally {
      pickerLoading.value = false;
    }
  },
  { immediate: true },
);

/** 校验表单（供父级提交前调用） */
async function validate(): Promise<boolean> {
  try {
    await formRef.value?.validate();
    return true;
  } catch {
    return false;
  }
}

/** 取表单值（提交时调用） */
function getValues(): Record<string, any> {
  return { ...model };
}

/**
 * 取可编辑字段值（办理人节点提交用）
 * @description 仅返回权限为 EDIT / REQUIRED 的字段，只读与隐藏字段不提交
 */
function getEditableValues(): Record<string, any> {
  const values: Record<string, any> = {};
  inputItems.value.forEach((item) => {
    const permission = permissionOf(item.code);
    if (permission === 'EDIT' || permission === 'REQUIRED') {
      values[item.code as string] = model[item.code as string];
    }
  });
  return values;
}

defineExpose({ getEditableValues, getValues, validate });
</script>

<template>
  <!-- 只读模式：信息展示网格 -->
  <div v-if="readonly" class="grid grid-cols-2 gap-x-6 gap-y-4">
    <div v-for="item in inputItems" :key="item.code">
      <div class="text-xs text-muted-foreground">{{ item.name }}</div>
      <div class="mt-1 break-all text-sm">
        {{ displayValue(item, (value ?? {})[item.code as string]) }}
      </div>
    </div>
    <div
      v-if="inputItems.length === 0"
      class="col-span-2 text-sm text-muted-foreground"
    >
      该流程未关联表单，无表单数据
    </div>
  </div>

  <!-- 编辑模式：动态表单 -->
  <Form
    v-else
    ref="formRef"
    :label-col="{ span: 6 }"
    :model="model"
    :wrapper-col="{ span: 18 }"
  >
    <Form.Item
      v-for="item in visibleItems"
      :key="item.code"
      :label="item.name"
      :name="item.code"
      :rules="rulesOf(item)"
    >
      <Input
        v-if="item.type === 'input'"
        v-model:value="model[item.code as string]"
        allow-clear
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
      />
      <Input.Password
        v-else-if="item.type === 'password'"
        v-model:value="model[item.code as string]"
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
      />
      <Input.TextArea
        v-else-if="item.type === 'textarea'"
        v-model:value="model[item.code as string]"
        :auto-size="{ minRows: 2, maxRows: 6 }"
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
      />
      <InputNumber
        v-else-if="item.type === 'number' || item.type === 'amount'"
        v-model:value="model[item.code as string]"
        class="w-full"
        :disabled="fieldReadonly(item)"
        :precision="item.type === 'amount' ? 2 : undefined"
        :placeholder="placeholderOf(item)"
      />
      <Select
        v-else-if="item.type === 'select'"
        v-model:value="model[item.code as string]"
        allow-clear
        :disabled="fieldReadonly(item)"
        :options="optionsOf(item)"
        :placeholder="placeholderOf(item)"
      />
      <RadioGroup
        v-else-if="item.type === 'radio'"
        v-model:value="model[item.code as string]"
        :disabled="fieldReadonly(item)"
      >
        <Radio v-for="opt in optionsOf(item)" :key="String(opt.value)" :value="opt.value">
          {{ opt.label }}
        </Radio>
      </RadioGroup>
      <CheckboxGroup
        v-else-if="item.type === 'checkbox'"
        v-model:value="model[item.code as string]"
        :disabled="fieldReadonly(item)"
      >
        <Checkbox v-for="opt in optionsOf(item)" :key="String(opt.value)" :value="opt.value">
          {{ opt.label }}
        </Checkbox>
      </CheckboxGroup>
      <Switch
        v-else-if="item.type === 'switch'"
        v-model:checked="model[item.code as string]"
        :disabled="fieldReadonly(item)"
      />
      <DatePicker
        v-else-if="item.type === 'date'"
        v-model:value="model[item.code as string]"
        class="w-full"
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
        value-format="YYYY-MM-DD"
      />
      <DatePicker
        v-else-if="item.type === 'datetime'"
        v-model:value="model[item.code as string]"
        class="w-full"
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
        show-time
        value-format="YYYY-MM-DD HH:mm:ss"
      />
      <TimePicker
        v-else-if="item.type === 'time'"
        v-model:value="model[item.code as string]"
        class="w-full"
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
        value-format="HH:mm:ss"
      />
      <Rate
        v-else-if="item.type === 'rate'"
        v-model:value="model[item.code as string]"
        :disabled="fieldReadonly(item)"
      />
      <Slider
        v-else-if="item.type === 'slider'"
        v-model:value="model[item.code as string]"
        class="w-full"
        :disabled="fieldReadonly(item)"
      />
      <Cascader
        v-else-if="item.type === 'cascader'"
        v-model:value="model[item.code as string]"
        class="w-full"
        :disabled="fieldReadonly(item)"
        :options="optionsOf(item)"
        :placeholder="placeholderOf(item)"
      />
      <RegionPicker
        v-else-if="item.type === 'region'"
        v-model="model[item.code as string]"
        class="w-full"
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
        :with-town="propsOf(item).withTown ?? true"
      />
      <MapPicker
        v-else-if="item.type === 'map'"
        v-model="model[item.code as string]"
        :disabled="fieldReadonly(item)"
        :city="propsOf(item).city"
      />
      <Select
        v-else-if="item.type === 'user-picker'"
        v-model:value="model[item.code as string]"
        allow-clear
        :disabled="fieldReadonly(item)"
        option-filter-prop="label"
        :options="userOptions"
        :placeholder="placeholderOf(item)"
        show-search
      />
      <TreeSelect
        v-else-if="item.type === 'org-picker'"
        v-model:value="model[item.code as string]"
        allow-clear
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
        :tree-data="orgTreeData"
        tree-node-filter-prop="title"
      />
      <!-- 兜底：upload / color-picker 等以文本录入 -->
      <Input
        v-else
        v-model:value="model[item.code as string]"
        allow-clear
        :disabled="fieldReadonly(item)"
        :placeholder="placeholderOf(item)"
      />
    </Form.Item>
  </Form>
</template>
