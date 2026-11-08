<script lang="ts">
/**
 * 省市区镇选择值（名称与编码成对，编码取 region.code，来自 /region）
 * @description 四级渐变：省 → 市 → 区/县 → 镇/乡/街道，
 * 选中某一级才展开下一级；上级变化时下级自动清空。
 */
export interface RegionValue {
  /** 省名称 */
  province?: string;
  /** 省编码（region.code） */
  provinceCode?: string;
  /** 市名称 */
  city?: string;
  /** 市编码（region.code） */
  cityCode?: string;
  /** 区/县名称 */
  district?: string;
  /** 区/县编码（region.code） */
  districtCode?: string;
  /** 镇/乡/街道名称 */
  town?: string;
  /** 镇编码（region.code） */
  townCode?: string;
}
</script>

<script setup lang="ts">
import type { DefaultOptionType } from 'ant-design-vue/es/cascader';

import type { RegionDTO, RegionTreeNodeDTO } from '#/api';

import { computed, onMounted, ref, watch } from 'vue';

import { Cascader } from 'ant-design-vue';

import { getRegionListApi, getRegionTreeApi } from '#/api';

/**
 * 通用省市区镇选择组件（Cascader 级联）
 * @description 数据来源 infra-server 行政区划接口：
 * - 省/市/区（level 1/2/3）经 `/region/tree` + level 一次性拉取，**模块级缓存**全局只请求一次，
 *   多实例（多表单）共享；本地构建三级树，逐级展开不再发请求；
 * - 镇/乡/街道（level 4）数据量大，**按区县惰性查询** `/region/list`（parentId = 区县ID），
 *   按 parentId 缓存，仅在展开到区县时才发起，并挂载到对应区县节点下；
 * - 回填（编辑态）支持**按编码反向显示**：由 provinceCode/cityCode/districtCode/townCode
 *   反查节点 id 还原完整级联路径；历史数据无编码（或编码失配）时退化为同级按名称匹配，
 *   仍匹配不到才以 placeholder 展示原文本，不阻塞保存。
 */
interface Props {
  /** 选择值（v-model），名称 + 编码成对 */
  modelValue?: RegionValue;
  /** 是否禁用 */
  disabled?: boolean;
  /** 是否展示「镇/乡/街道」一级（默认展示） */
  withTown?: boolean;
}

const props = withDefaults(defineProps<Props>(), {
  disabled: false,
  modelValue: () => ({}),
  withTown: true,
});

const emit = defineEmits<{
  /** 选择变化（与 update:modelValue 同载荷，便于父级监听） */
  change: [value: RegionValue];
  /** 选择变化（名称 + 编码） */
  'update:modelValue': [value: RegionValue];
}>();

/** Cascader 选项（区划节点，value 为节点 id，code 为行政区划编码） */
interface RegionOption {
  children?: RegionOption[];
  code?: string;
  isLeaf?: boolean;
  label: string;
  value: number;
}

/** 树形接口在 level 过滤下返回扁平根列表；防御性展平，兼容后端返回嵌套结构 */
function flattenTree(nodes?: RegionTreeNodeDTO[]): RegionTreeNodeDTO[] {
  const result: RegionTreeNodeDTO[] = [];
  const walk = (list?: RegionTreeNodeDTO[]) => {
    (list ?? []).forEach((node) => {
      result.push(node);
      walk(node.children);
    });
  };
  walk(nodes);
  return result;
}

/** 按 level 拉取行政区划（省 1 / 市 2 / 区县 3） */
function loadLevelTree(level: number): Promise<RegionTreeNodeDTO[]> {
  return getRegionTreeApi({ level, status: 'ENABLE' })
    .then((tree) => flattenTree(tree))
    .catch(() => []);
}

/** 省列表缓存（模块级，全局只请求一次） */
let provincesCache: null | Promise<RegionTreeNodeDTO[]> = null;
/** 市列表缓存（模块级，全局只请求一次） */
let citiesCache: null | Promise<RegionTreeNodeDTO[]> = null;
/** 区县列表缓存（模块级，全局只请求一次） */
let districtsCache: null | Promise<RegionTreeNodeDTO[]> = null;
/** 镇列表缓存（按区县 parentId 惰性查询） */
const townCache = new Map<number, Promise<RegionDTO[]>>();

/** 省/市/区全量数据（组件实例内使用） */
const provinces = ref<RegionTreeNodeDTO[]>([]);
const cities = ref<RegionTreeNodeDTO[]>([]);
const districts = ref<RegionTreeNodeDTO[]>([]);

/** 级联树（省→市→区，镇按区县惰性挂载到区县节点 children 下） */
const treeOptions = ref<RegionOption[]>([]);
/** 当前选中路径（节点 id 数组，长度 2~4） */
const activePath = ref<number[]>([]);

const baseLoading = ref(false);
const baseLoaded = ref(false);

/** 由省/市/区扁平数据本地构建三级树（区县标记 isLeaf=false，镇待惰性加载） */
function buildTree(): RegionOption[] {
  return provinces.value.map((province) => ({
    value: province.id as number,
    label: province.name ?? '',
    code: province.code,
    children: cities.value
      .filter((city) => city.parentId === province.id)
      .map((city) => ({
        value: city.id as number,
        label: city.name ?? '',
        code: city.code,
        children: districts.value
          .filter((district) => district.parentId === city.id)
          .map((district) => ({
            value: district.id as number,
            label: district.name ?? '',
            code: district.code,
            // 镇数据惰性加载：标记为非叶子，展开区县时才触发 loadData 查询
            isLeaf: !props.withTown,
          })),
      })),
  }));
}

/** 树内按节点 id 查找（含子级递归） */
function findNode(nodes: RegionOption[], id: number): RegionOption | undefined {
  for (const node of nodes) {
    if (node.value === id) {
      return node;
    }
    const found = node.children?.length
      ? findNode(node.children, id)
      : undefined;
    if (found) {
      return found;
    }
  }
  return undefined;
}

/** 区划节点 → 级联选项 */
function toOption(item: RegionDTO | RegionTreeNodeDTO): RegionOption {
  return {
    value: item.id as number,
    label: item.name ?? '',
    code: item.code,
    isLeaf: true,
  };
}

/**
 * 惰性加载镇列表（按区县缓存），并挂载到级联树对应区县节点下
 * @param districtId 区县节点 id
 */
async function loadTowns(districtId: number): Promise<RegionDTO[]> {
  let promise = townCache.get(districtId);
  if (!promise) {
    promise = getRegionListApi({
      parentId: districtId,
      level: 4,
      status: 'ENABLE',
      limitSize: 1000,
    }).catch(() => [] as RegionDTO[]);
    townCache.set(districtId, promise);
  }
  const list = await promise;
  // 挂载到树的区县节点下：供 Cascader 展示与按编码回填
  const node = findNode(treeOptions.value, districtId);
  if (node) {
    if (list.length > 0) {
      if (!node.children?.length) {
        node.children = list.map((item) => toOption(item));
      }
    } else {
      // 部分区县没有镇/乡/街道（如直辖市、开发区）：区县自身作为叶子，
      // 否则 Cascader 认为还要展开第四级，导致选不到区县、编辑态也无法回填
      node.isLeaf = true;
    }
  }
  return list;
}

/**
 * Cascader 展开到区县时的惰性加载（loadData）
 * @description 省/市子级已在本地树中；仅区县（第三级）需要查询镇列表。
 * 选中区县不关闭菜单，镇加载完成后自动展开第四列。
 */
async function handleLoadData(selectedOptions?: DefaultOptionType[]) {
  // 不展示镇级别时，区县即叶子，无需查询 / 挂载第四级
  if (!props.withTown) return;
  const last = selectedOptions?.[selectedOptions.length - 1] as
    | RegionOption
    | undefined;
  if (!last || selectedOptions?.length !== 3 || last.children?.length) {
    return;
  }
  // 只负责把镇列表挂到区县节点下；无镇时 loadTowns 会把区县标记为叶子
  const list = await loadTowns(last.value);
  if (list.length === 0 && selectedOptions?.length === 3) {
    // 无镇区县：直接按「选到区县」回填，面板保持展开
    // （不主动 blur：blur 后输入框失焦，再次点击常常打不开面板）
    handleChange(
      selectedOptions.map((item) => item.value as number | string),
      selectedOptions,
    );
  }
}

/** 区划节点的最小匹配形状（省 / 市 / 区 / 镇通用） */
interface RegionLike {
  code?: string;
  name?: string;
  parentId?: number;
}

/**
 * 按编码反查同级节点；无编码或编码失配时退化为按名称匹配。
 * 名称匹配限定在同一父级下，避免不同省市的同名区县串位。
 */
function findRegion<T extends RegionLike>(
  list: T[],
  code?: string,
  name?: string,
  parentId?: number,
): T | undefined {
  const scoped =
    parentId === undefined
      ? list
      : list.filter((item) => item.parentId === parentId);
  const byCode = code ? scoped.find((item) => item.code === code) : undefined;
  return (
    byCode ?? (name ? scoped.find((item) => item.name === name) : undefined)
  );
}

/**
 * 由外部值回填级联路径（按编码反向显示，无编码时按名称回退）
 * @description 逐级反查节点 id；镇需要先惰性加载再匹配。
 * 编码与名称均匹配不到时路径置空，由 placeholder 展示原文本，不阻塞保存。
 */
async function hydrate(value: RegionValue) {
  if (!baseLoaded.value) {
    return;
  }
  const province = findRegion(
    provinces.value,
    value.provinceCode,
    value.province,
  );
  if (!province) {
    activePath.value = [];
    return;
  }
  const city = findRegion(
    cities.value,
    value.cityCode,
    value.city,
    province.id,
  );
  if (!city) {
    activePath.value = [province.id as number];
    return;
  }
  const district = findRegion(
    districts.value,
    value.districtCode,
    value.district,
    city.id,
  );
  if (!district) {
    activePath.value = [province.id as number, city.id as number];
    return;
  }
  const basePath = [
    province.id as number,
    city.id as number,
    district.id as number,
  ];
  // 不展示镇级别，或未录入镇信息：以区县为最终选中项
  if (!props.withTown || (!value.townCode && !value.town)) {
    // 展示镇级别时，先判定该区县下是否有镇（无镇时区县会被标记为叶子），
    // 否则三级路径指向非叶子节点，回填时无法正常显示
    if (props.withTown) await loadTowns(district.id as number);
    activePath.value = basePath;
    return;
  }
  // 镇编码 / 名称存在：先惰性加载该区县下的镇，再匹配还原第四级
  const list = await loadTowns(district.id as number);
  const town = findRegion(list, value.townCode, value.town, district.id);
  activePath.value = town ? [...basePath, town.id as number] : basePath;
}

/** 级联选择变化：按路径层级取名称 + 编码发射 */
function handleChange(
  value?: Array<Array<number | string> | number | string>,
  selectedOptions?: DefaultOptionType[] | DefaultOptionType[][],
) {
  const path = (Array.isArray(value) ? value : []) as Array<number | string>;
  const options = (
    Array.isArray(selectedOptions) ? selectedOptions : []
  ) as DefaultOptionType[];
  const result: RegionValue = {};
  if (options[0]) {
    result.province = options[0].label;
    result.provinceCode = options[0].code;
  }
  if (options[1]) {
    result.city = options[1].label;
    result.cityCode = options[1].code;
  }
  if (options[2]) {
    result.district = options[2].label;
    result.districtCode = options[2].code;
  }
  if (options[3]) {
    result.town = options[3].label;
    result.townCode = options[3].code;
  }
  activePath.value = path.filter((id): id is number => typeof id === 'number');
  emit('update:modelValue', result);
  emit('change', result);
}

/** 编码与名称均无法匹配时，用原文作为 placeholder 提示 */
const placeholderText = computed(
  () =>
    [
      props.modelValue?.province,
      props.modelValue?.city,
      props.modelValue?.district,
      props.modelValue?.town,
    ]
      .filter(Boolean)
      .join(' / ') || '请选择省 / 市 / 区(县)',
);

onMounted(async () => {
  baseLoading.value = true;
  try {
    if (!provincesCache) {
      provincesCache = loadLevelTree(1);
    }
    if (!citiesCache) {
      citiesCache = loadLevelTree(2);
    }
    if (!districtsCache) {
      districtsCache = loadLevelTree(3);
    }
    const [provinceList, cityList, districtList] = await Promise.all([
      provincesCache,
      citiesCache,
      districtsCache,
    ]);
    provinces.value = provinceList;
    cities.value = cityList;
    districts.value = districtList;
    treeOptions.value = buildTree();
    baseLoaded.value = true;
    await hydrate(props.modelValue ?? {});
  } finally {
    baseLoading.value = false;
  }
});

/** 外部值变化（如表单重置 / 回填）时同步级联路径 */
watch(
  () => props.modelValue,
  (value) => {
    void hydrate(value ?? {});
  },
);
</script>

<template>
  <Cascader
    :value="activePath"
    :disabled="props.disabled"
    :load-data="handleLoadData"
    :options="treeOptions"
    :placeholder="placeholderText"
    allow-clear
    class="w-full"
    @change="handleChange"
  />
</template>
