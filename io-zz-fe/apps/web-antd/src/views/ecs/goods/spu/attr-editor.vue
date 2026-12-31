<script setup lang="ts">
import type {
  GoodsAttrDTO,
  GoodsSpuAttrValueDTO,
  GoodsSpuDTO,
  GoodsSpuUpsertParams,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Button, Form, Input, message, Select, Spin } from 'ant-design-vue';

import { getGoodsAttrListApi, upsertGoodsSpuApi } from '#/api';

/**
 * SPU 属性维护（详情「属性」Tab）
 * @description 加载适用范围含 SPU 的属性定义，按属性类型渲染录入控件；
 * 保存时只提交 id / name / attrs，其余字段不传由后端保持原值（避免覆盖主图、图文详情等）。
 */
const props = defineProps<{
  /** 当前 SPU（attrs 为已保存的属性取值） */
  spu?: GoodsSpuDTO;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级刷新详情） */
  saved: [];
}>();

const loading = ref(false);
const saving = ref(false);

/** 适用范围含 SPU 且启用的属性定义 */
const spuAttrs = ref<GoodsAttrDTO[]>([]);

/** 属性取值（按 attrId 索引，MULTI_SELECT 为数组） */
const attrValues = reactive<Record<number, string | string[]>>({});

/** 把 SPU 已保存的取值回填到表单 */
function fillValues() {
  const valueMap = new Map<number, string[]>();
  (props.spu?.attrs ?? []).forEach((item: GoodsSpuAttrValueDTO) => {
    if (item.attrId === undefined || item.attrId === null) {
      return;
    }
    const list = valueMap.get(item.attrId) ?? [];
    list.push(item.attrValue ?? '');
    valueMap.set(item.attrId, list);
  });
  Object.keys(attrValues).forEach((key) => delete attrValues[Number(key)]);
  spuAttrs.value.forEach((attr) => {
    if (attr.id === undefined) {
      return;
    }
    const list = valueMap.get(attr.id) ?? [];
    attrValues[attr.id] = attr.type === 'MULTI_SELECT' ? list : (list[0] ?? '');
  });
}

/** 加载属性定义 + 回填取值 */
async function loadData() {
  loading.value = true;
  try {
    const list = await getGoodsAttrListApi({ limitSize: 1000 });
    spuAttrs.value = (list as GoodsAttrDTO[]).filter(
      (attr) => (attr.scopes ?? []).includes('SPU') && attr.status === 'ENABLE',
    );
    fillValues();
  } finally {
    loading.value = false;
  }
}

/** SPU 变化（含首次进入）时重新加载属性定义并回填 */
watch(() => props.spu?.id, () => loadData(), { immediate: true });

/** 外部取值变化（如保存后详情刷新）时重新回填 */
watch(() => props.spu?.attrs, () => fillValues(), { deep: true });

/** 保存属性取值（ref 维度全量覆盖，空值即清除该属性） */
async function save() {
  const spu = props.spu;
  if (!spu?.id) {
    return;
  }
  const attrs = spuAttrs.value.flatMap((attr) => {
    if (attr.id === undefined) {
      return [];
    }
    const value = attrValues[attr.id];
    if (attr.type === 'MULTI_SELECT') {
      return (Array.isArray(value) ? value : []).map((code) => ({
        attrId: attr.id as number,
        attrCode: attr.code,
        attrName: attr.name,
        attrValue: code,
      }));
    }
    return typeof value === 'string' && value
      ? [
          {
            attrId: attr.id,
            attrCode: attr.code,
            attrName: attr.name,
            attrValue: value,
          },
        ]
      : [];
  });

  const params: GoodsSpuUpsertParams = {
    id: spu.id,
    name: spu.name,
    attrs,
  };
  saving.value = true;
  try {
    await upsertGoodsSpuApi(params);
    message.success('属性已保存');
    emit('saved');
  } finally {
    saving.value = false;
  }
}

defineExpose({ save });
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="spuAttrs.length">
      <Form layout="vertical">
        <Form.Item
          v-for="attr in spuAttrs"
          :key="attr.id"
          :label="attr.name"
        >
          <Input
            v-if="attr.type === 'INPUT'"
            :value="(attrValues[attr.id!] as string) ?? ''"
            placeholder="请输入"
            @update:value="(v: string) => (attrValues[attr.id!] = v)"
          />
          <Select
            v-else-if="attr.type === 'SELECT'"
            :value="(attrValues[attr.id!] as string)"
            allow-clear
            placeholder="请选择"
            :options="(attr.options ?? []).map((o) => ({ label: o.name, value: o.code }))"
            @update:value="(v: any) => { attrValues[attr.id!] = (v ?? '') as string; }"
          />
          <Select
            v-else
            :value="(attrValues[attr.id!] as string[])"
            allow-clear
            mode="multiple"
            placeholder="请选择（可多选）"
            :options="(attr.options ?? []).map((o) => ({ label: o.name, value: o.code }))"
            @update:value="(v: any) => { attrValues[attr.id!] = (v ?? []) as string[]; }"
          />
        </Form.Item>
      </Form>
      <Button type="primary" :loading="saving" @click="save">保存属性</Button>
    </template>
    <Alert
      v-else-if="!loading"
      message="暂无适用范围为 SPU 的属性"
      show-icon
      type="info"
    >
      <template #description>
        请先在「商品属性」中维护属性定义，并将适用范围勾选为 SPU。
      </template>
    </Alert>
  </Spin>
</template>
