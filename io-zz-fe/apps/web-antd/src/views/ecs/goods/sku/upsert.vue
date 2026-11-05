<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GoodsAttachmentInput,
  GoodsAttrDTO,
  GoodsAttrType,
  GoodsSkuDTO,
  GoodsSkuUpsertParams,
  GoodsSpuDTO,
  OrderDeliveryType,
  OrderItemType,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getAvailableDeliveryTypesByType,
  getGoodsAttrListApi,
  getGoodsSkuDeliveryTypeOptions,
  getGoodsSkuDetailApi,
  getGoodsSkuStatusOptions,
  getGoodsSkuTypeOptions,
  getGoodsSpuDetailApi,
  getGoodsSpuListApi,
  GOODS_SKU_DELIVERY_TYPE_OPTIONS,
  GOODS_SKU_TYPE_OPTIONS,
  upsertGoodsSkuApi,
} from '#/api';

import AttachmentManager from '#/components/attachment/AttachmentManager.vue';
import ImageUploader from '#/components/uploader/ImageUploader.vue';

const props = defineProps<{
  id?: number;
  /** 由 SPU 列表 / SPU 详情带入的预设 SPU（新增时默认归属并锁定） */
  spuId?: number;
  /** 预设 SPU 名称（选项缺省时用于回显，避免下拉只显示 ID） */
  spuName?: string;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  attachments: GoodsAttachmentInput[];
  code?: string;
  deliveryMethods: OrderDeliveryType[];
  id?: number;
  image?: string;
  marketPrice?: number;
  name: string;
  price?: number;
  priority?: number;
  spuId?: number;
  status?: EnableStatus;
  type: OrderItemType;
}>({
  name: '',
  code: undefined,
  deliveryMethods: [],
  spuId: undefined,
  image: undefined,
  price: undefined,
  marketPrice: undefined,
  attachments: [],
  priority: 0,
  status: 'ENABLE',
  type: 'PHYSICAL',
});

/** 销售属性取值（按 attrId 索引，MULTI_SELECT 为数组） */
const attrValues = reactive<Record<number, string | string[]>>({});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入SKU名称', trigger: 'blur' }],
  spuId: [{ required: true, message: '请选择所属SPU', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);
/** 字典内置兜底作为初值，避免 web-options 返回前下拉为空 */
const typeOptions = ref<WebOption[]>(GOODS_SKU_TYPE_OPTIONS);
const deliveryTypeOptions = ref<WebOption[]>(GOODS_SKU_DELIVERY_TYPE_OPTIONS);
const spuOptions = ref<{ label: string; value: number }[]>([]);

/** 虚拟商品恒虚拟发货，无需声明履约方式 */
const isVirtual = computed(() => editForm.type === 'VIRTUAL');

/** 当前商品类型允许的履约方式（映射由后端 Sku.ProductType 经字典下发） */
const allowedDeliveryTypes = computed(() =>
  getAvailableDeliveryTypesByType(editForm.type, typeOptions.value),
);

/** 可声明的履约方式下拉选项 */
const deliveryMethodOptions = computed(() =>
  allowedDeliveryTypes.value.map((code) => ({
    label:
      deliveryTypeOptions.value.find((item) => item.code === code)?.name ??
      code,
    value: code,
  })),
);

/** 「按类型缺省」的说明文案，随商品类型的可用集合动态生成 */
const deliveryMethodHint = computed(() =>
  isVirtual.value
    ? '虚拟商品固定按虚拟发货履约。'
    : `下单时只能选择此处声明的方式；留空表示按缺省支持 ${deliveryMethodOptions.value
        .map((item) => item.label)
        .join(' / ')}。`,
);

/** 新增且由外部带入 SPU 时锁定归属，避免误挂到其它 SPU */
const lockSpu = computed(() => !isEdit.value && props.spuId !== undefined);

/** 保证下拉里有当前 SPU：SPU 可能不在启用列表中，用传入名称兜底，避免只显示 ID */
function ensureSpuOption(spuId: number, spuName?: string) {
  const label = spuName?.trim() || `SPU ${spuId}`;
  const index = spuOptions.value.findIndex((item) => item.value === spuId);
  if (index >= 0) {
    spuOptions.value[index] = { label, value: spuId };
    return;
  }
  spuOptions.value = [{ label, value: spuId }, ...spuOptions.value];
}

/** 当前 SPU 的名称/分类/品牌（只读展示，从 SPU 冗余） */
const spuRef = reactive<{
  categoryName?: string;
  brandName?: string;
  spuName?: string;
}>({
  categoryName: undefined,
  brandName: undefined,
  spuName: undefined,
});

/** 销售属性定义（scope=SKU 且启用） */
const salesAttrs = ref<GoodsAttrDTO[]>([]);

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.spuId = undefined;
  editForm.image = undefined;
  editForm.price = undefined;
  editForm.marketPrice = undefined;
  editForm.attachments = [];
  editForm.priority = 0;
  editForm.status = 'ENABLE';
  editForm.type = 'PHYSICAL';
  editForm.deliveryMethods = [];
  Object.keys(attrValues).forEach((k) => delete attrValues[Number(k)]);
  spuRef.categoryName = undefined;
  spuRef.brandName = undefined;
  spuRef.spuName = undefined;
}

/** 根据 SPU 回填分类/品牌只读展示信息，并保证下拉选项里有该 SPU */
async function refreshSpuRef(spuId?: number) {
  if (!spuId) {
    spuRef.categoryName = undefined;
    spuRef.brandName = undefined;
    spuRef.spuName = undefined;
    return;
  }
  ensureSpuOption(spuId, props.spuName);
  const spu = await getGoodsSpuDetailApi(spuId, {
    needAttrs: false,
    needAttachments: false,
    needSku: false,
  }).catch(() => null);
  if (spu) {
    spuRef.spuName = spu.name;
    spuRef.categoryName = spu.categoryName ?? undefined;
    spuRef.brandName = spu.brandName ?? undefined;
    ensureSpuOption(spuId, spu.name);
  }
}

/** 将详情里的销售属性取值回填到表单（按 attrId 归集，MULTI_SELECT 为数组） */
function fillAttrValues(detail: GoodsSkuDTO) {
  const valueMap = new Map<number, string[]>();
  (detail.attrs ?? []).forEach((a) => {
    const arr = valueMap.get(a.attrId!) ?? [];
    arr.push(a.attrValue ?? '');
    valueMap.set(a.attrId!, arr);
  });
  salesAttrs.value.forEach((attr) => {
    const vals = valueMap.get(attr.id!) ?? [];
    if (attr.type === ('MULTI_SELECT' as GoodsAttrType)) {
      attrValues[attr.id!] = vals;
    } else {
      attrValues[attr.id!] = vals[0] ?? '';
    }
  });
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    loading.value = true;
    try {
      // 候选：SPU 列表 + 销售属性定义（失败不影响主流程）
      await getGoodsSpuListApi({ status: 'ENABLE', limitSize: 1000 })
        .then((list: GoodsSpuDTO[]) => {
          spuOptions.value = list.map((s) => ({ label: s.name, value: s.id }));
        })
        .catch(() => {});
      await getGoodsAttrListApi({ limitSize: 1000 })
        .then((list) => {
          salesAttrs.value = (list as GoodsAttrDTO[]).filter(
            (a) => (a.scopes ?? []).includes('SKU') && a.status === 'ENABLE',
          );
        })
        .catch(() => {});

      if (isEdit.value && id) {
        const detail = await getGoodsSkuDetailApi(id as number);
        editForm.id = detail.id;
        editForm.name = detail.name;
        editForm.code = detail.code || undefined;
        editForm.spuId = detail.spuId ?? undefined;
        editForm.image = detail.image || undefined;
        editForm.price = detail.price;
        editForm.marketPrice = detail.marketPrice ?? undefined;
        editForm.priority = detail.priority ?? 0;
        editForm.status = detail.status ?? 'ENABLE';
        editForm.type = detail.type ?? 'PHYSICAL';
        editForm.deliveryMethods = (detail.deliveryMethods ?? []).filter(
          (item) => item !== 'VIRTUAL',
        );
        spuRef.spuName = detail.spuName ?? undefined;
        spuRef.categoryName = detail.categoryName ?? undefined;
        spuRef.brandName = detail.brandName ?? undefined;
        if (detail.spuId) {
          ensureSpuOption(detail.spuId, detail.spuName ?? undefined);
        }
        fillAttrValues(detail);
        editForm.attachments = (detail.attachments ?? []).map((a) => ({
          name: a.name,
          fileType: a.fileType ?? 'IMAGE',
          url: a.url ?? '',
          priority: a.priority ?? 0,
        }));
      } else if (props.spuId) {
        editForm.spuId = props.spuId;
        await refreshSpuRef(props.spuId);
      }
    } catch {
      message.error('SKU详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** SPU 选择变化：刷新只读的分类/品牌展示 */
watch(
  () => editForm.spuId,
  (spuId) => {
    if (!isEdit.value) {
      refreshSpuRef(spuId);
    }
  },
);

getGoodsSkuStatusOptions().then((options) => {
  statusOptions.value = options;
});
getGoodsSkuTypeOptions().then((options) => {
  typeOptions.value = options;
});
getGoodsSkuDeliveryTypeOptions().then((options) => {
  deliveryTypeOptions.value = options;
});

async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const attrs = salesAttrs.value.flatMap((attr) => {
      const v = attrValues[attr.id!];
      if (attr.type === ('MULTI_SELECT' as GoodsAttrType)) {
        return (Array.isArray(v) ? v : []).map((code) => ({
          attrId: attr.id!,
          attrCode: attr.code,
          attrName: attr.name,
          attrValue: code,
        }));
      }
      return typeof v === 'string' && v
        ? [
            {
              attrId: attr.id!,
              attrCode: attr.code,
              attrName: attr.name,
              attrValue: v,
            },
          ]
        : [];
    });

    const params: GoodsSkuUpsertParams = {
      name: editForm.name,
      spuId: editForm.spuId!,
      price: editForm.price,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
      type: editForm.type,
      // 只提交该商品类型允许的履约方式；虚拟商品表单不产生选中值，等价于不声明
      deliveryMethods: editForm.deliveryMethods.filter((item) =>
        allowedDeliveryTypes.value.includes(item),
      ),
      attrs,
      attachments: editForm.attachments,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    // 图片：用 undefined 区分「未改动」与「清空」，清空时传空串才能真正覆盖旧值
    if (editForm.image !== undefined) params.image = editForm.image;
    if (editForm.marketPrice != null) params.marketPrice = editForm.marketPrice;
    await upsertGoodsSkuApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="SKU 说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>SKU 归属一个 SPU，分类 / 品牌自动继承 SPU（只读）。</li>
          <li>
            商品类型决定可用履约方式：虚拟商品恒虚拟发货；实物商品可限定支持的方式，留空则默认支持该类型全部方式。
          </li>
          <li>
            销售属性（scope=SKU）在此勾选取值，存于通用属性关联表；编码创建后不可修改。
          </li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="SKU名称" name="name">
        <Input
          v-model:value="editForm.name"
          placeholder="请输入SKU名称（含规格）"
        />
      </Form.Item>
      <Form.Item label="SKU编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="所属SPU" name="spuId">
        <Select
          v-model:value="editForm.spuId"
          :disabled="isEdit || lockSpu"
          placeholder="请选择SPU"
          show-search
          :options="spuOptions"
          :filter-option="
            (input: string, option: any) =>
              String(option?.label ?? '')
                .toLowerCase()
                .includes(input.toLowerCase())
          "
        />
      </Form.Item>
      <Form.Item label="分类/品牌">
        <div class="text-sm text-muted-foreground">
          {{ spuRef.categoryName || '未关联分类' }}
          <span class="mx-2 text-border">/</span>
          {{ spuRef.brandName || '未关联品牌' }}
        </div>
      </Form.Item>
      <Form.Item label="图片" name="image">
        <ImageUploader
          v-model="editForm.image"
          biz-type="sku-image"
          tip="上传图片（1:1 裁剪）后获得访问地址，保存时提交"
        />
      </Form.Item>
      <Form.Item label="销售价" name="price">
        <InputNumber
          v-model:value="editForm.price"
          :min="0"
          :precision="2"
          class="w-full"
          placeholder="单位：元"
        />
      </Form.Item>
      <Form.Item label="市场价" name="marketPrice">
        <InputNumber
          v-model:value="editForm.marketPrice"
          :min="0"
          :precision="2"
          class="w-full"
          placeholder="单位：元（划线价，可选）"
        />
      </Form.Item>
      <Form.Item label="排序" name="priority">
        <InputNumber
          v-model:value="editForm.priority"
          :min="0"
          class="w-full"
          placeholder="数字越小越靠前"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
        />
      </Form.Item>
      <Form.Item label="商品类型" name="type">
        <Select
          v-model:value="editForm.type"
          :options="
            typeOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
        <template #extra>
          <div class="text-xs text-muted-foreground">
            虚拟商品下单恒按「虚拟发货」履约，无需收货地址。
          </div>
        </template>
      </Form.Item>
      <Form.Item label="支持履约方式">
        <Select
          v-if="!isVirtual"
          v-model:value="editForm.deliveryMethods"
          :options="deliveryMethodOptions"
          allow-clear
          mode="multiple"
          placeholder="留空表示按商品类型缺省"
        />
        <div v-else class="text-sm text-muted-foreground">
          虚拟发货（固定，无需配置）
        </div>
        <template #extra>
          <div class="text-xs text-muted-foreground">
            {{ deliveryMethodHint }}
          </div>
        </template>
      </Form.Item>

      <!-- 销售属性（动态，按 attr 类型渲染录入控件） -->
      <template v-if="salesAttrs.length">
        <Form.Item label="销售属性">
          <Alert
            class="[&_.ant-alert-description]:text-xs"
            show-icon
            type="info"
          >
            <template #description
              >以下属性按 SPU 的销售属性定义生成，决定该 SKU
              的规格维度</template
            >
          </Alert>
        </Form.Item>
        <Form.Item v-for="attr in salesAttrs" :key="attr.id" :label="attr.name">
          <Input
            v-if="attr.type === ('INPUT' as GoodsAttrType)"
            :value="(attrValues[attr.id!] as string) ?? ''"
            placeholder="请输入"
            @update:value="(v: string) => (attrValues[attr.id!] = v)"
          />
          <Select
            v-else-if="attr.type === ('SELECT' as GoodsAttrType)"
            :value="attrValues[attr.id!] as string"
            allow-clear
            placeholder="请选择"
            :options="
              (attr.options ?? []).map((o) => ({
                label: o.name,
                value: o.code,
              }))
            "
            @update:value="
              (v: any) => {
                attrValues[attr.id!] = v as string | string[];
              }
            "
          />
          <Select
            v-else
            :value="attrValues[attr.id!] as string[]"
            allow-clear
            mode="multiple"
            placeholder="请选择（可多选）"
            :options="
              (attr.options ?? []).map((o) => ({
                label: o.name,
                value: o.code,
              }))
            "
            @update:value="
              (v: any) => {
                attrValues[attr.id!] = v as string | string[];
              }
            "
          />
        </Form.Item>
      </template>

      <Form.Item label="附件">
        <AttachmentManager v-model="editForm.attachments" />
      </Form.Item>
    </Form>
  </Spin>
</template>
