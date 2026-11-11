/**
 * 报表基础信息表单（列表报表 / 大屏报表共用）
 * @description
 * - 列表与大屏共用 report_def 的基础字段，但编辑页各自独立：
 *   列表报表只维护「引用一个数据集」，大屏报表的数据由画布组件各自引用（可多个数据集）；
 * - 本 composable 负责公共字段的加载、校验与保存，展示配置由各自编辑页生成后传入。
 */
import type {
  ReportCategoryTreeNode,
  ReportDatasetDTO,
  ReportDataSourceDTO,
  ReportDefDTO,
  ReportDefUpsertParams,
  ReportListViewConfig,
  ReportMode,
  ReportScreenConfig,
} from '#/api';

import { computed, reactive, ref } from 'vue';

import { message } from 'ant-design-vue';

import {
  getReportCategoryTreeApi,
  getReportDatasetListApi,
  getReportDataSourceListApi,
  getReportDefDetailApi,
  upsertReportDefApi,
} from '#/api';

import { parseScreenConfig } from '../screen/types';

/** 分类树 → TreeSelect 选项 */
export interface CategoryTreeOption {
  children?: CategoryTreeOption[];
  label: string;
  value: number;
}

/** 报表基础表单字段 */
export interface ReportFormModel {
  id?: number;
  code: string;
  name: string;
  categoryId?: number;
  datasetId?: number;
  description: string;
  status: 'DISABLE' | 'ENABLE';
  priority: number;
}

function toCategoryOptions(
  nodes: ReportCategoryTreeNode[],
): CategoryTreeOption[] {
  return nodes.map((node) => ({
    children: node.children?.length
      ? toCategoryOptions(node.children)
      : undefined,
    label: node.name,
    value: node.id,
  }));
}

/** 报表编码由系统生成：R + 时间戳 + 3 位随机数 */
function nextReportCode() {
  const now = new Date();
  const pad = (value: number) => String(value).padStart(2, '0');
  const random = String(Math.floor(Math.random() * 1000)).padStart(3, '0');
  return `R${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}${random}`;
}

/**
 * 报表基础信息表单
 * @param mode 当前编辑页的报表模式（列表页固定 LIST，大屏页固定 SCREEN）
 */
export function useReportForm(mode: ReportMode) {
  const loading = ref(false);
  const saving = ref(false);

  const categoryTree = ref<ReportCategoryTreeNode[]>([]);
  const datasets = ref<ReportDatasetDTO[]>([]);
  /** 数据源：大屏预览数据集 DSL 时需要 dataSourceId */
  const dataSources = ref<ReportDataSourceDTO[]>([]);
  /** 大屏已保存的画布配置（编辑时回填设计器） */
  const screenInitial = ref<ReportScreenConfig>();

  const form = reactive<ReportFormModel>({
    id: undefined,
    code: '',
    name: '',
    categoryId: undefined,
    datasetId: undefined,
    description: '',
    status: 'ENABLE',
    priority: 0,
  });

  /** 列表报表必须有唯一主数据集；大屏报表的数据来自画布组件 */
  const isList = mode === 'LIST';

  const categoryTreeOptions = computed(() =>
    toCategoryOptions(categoryTree.value),
  );

  const datasetOptions = computed(() =>
    datasets.value.map((item) => ({
      label: `${item.name || item.code}（${item.code}）`,
      value: item.id as number,
    })),
  );

  const selectedDataset = computed(() =>
    datasets.value.find((item) => item.id === form.datasetId),
  );

  async function loadOptions() {
    const [tree, dataSourceList, datasetList] = await Promise.all([
      getReportCategoryTreeApi({ status: 'ENABLE' }),
      getReportDataSourceListApi({ limitSize: 200 }),
      // 大屏要引用多个数据集，这里不过滤状态，避免已绑定但停用的数据集显示为空
      getReportDatasetListApi({ limitSize: 500 }),
    ]);
    categoryTree.value = tree;
    dataSources.value = dataSourceList;
    datasets.value = datasetList;
  }

  /** 重置为新增默认值（保留已加载的下拉数据） */
  function reset() {
    form.id = undefined;
    form.code = '';
    form.name = '';
    form.categoryId = undefined;
    form.datasetId = undefined;
    form.description = '';
    form.status = 'ENABLE';
    form.priority = 0;
    screenInitial.value = undefined;
  }

  function applyDetail(detail: ReportDefDTO) {
    form.id = detail.id;
    form.code = detail.code ?? '';
    form.name = detail.name ?? '';
    form.categoryId = detail.categoryId;
    // 后端 dataset_id 为 not null default 0，0 视为未绑定
    form.datasetId = detail.datasetId || undefined;
    form.description = detail.description ?? '';
    form.status = detail.status ?? 'ENABLE';
    form.priority = detail.priority ?? 0;
    if (mode === 'SCREEN') {
      screenInitial.value = parseScreenConfig(detail.viewConfig);
    }
  }

  /**
   * 载入报表：先加载下拉，再按 id 回填；不传 id 表示新增
   * @description 加载失败只提示，不抛出，避免打断抽屉/页面渲染
   */
  async function init(id?: number) {
    loading.value = true;
    try {
      await loadOptions();
      reset();
      if (id !== undefined && Number.isInteger(id) && id > 0) {
        applyDetail(await getReportDefDetailApi(id));
      }
    } catch {
      message.error('报表详情加载失败');
    } finally {
      loading.value = false;
    }
  }

  /**
   * 列表报表新增时选择数据集：名称 / 分类 / 状态按数据集带入默认值
   * @description 名称为空或仍是「某个数据集名称」时跟随切换，用户自定义过的名称不覆盖；
   * 分类同理只在空值时带入，避免覆盖用户选择。
   */
  function handleDatasetChange(value?: number) {
    const dataset = datasets.value.find((item) => item.id === value);
    if (!dataset || form.id !== undefined) {
      return;
    }
    const untouchedName =
      !form.name || datasets.value.some((item) => item.name === form.name);
    if (untouchedName) {
      form.name = dataset.name ?? '';
    }
    if (!form.categoryId) {
      form.categoryId = dataset.categoryId;
    }
    form.status = dataset.status ?? 'ENABLE';
  }

  /**
   * 提交新增/修改
   * @param viewConfig 展示配置：列表为列配置，大屏为画布布局
   * @returns 是否保存成功（校验失败或接口异常返回 false）
   */
  async function submit(
    viewConfig?: ReportListViewConfig | ReportScreenConfig,
  ): Promise<boolean> {
    const name = form.name.trim();
    if (!name) {
      message.warning('请填写报表名称');
      return false;
    }
    if (!form.categoryId) {
      message.warning('请选择报表分类');
      return false;
    }
    if (isList && !form.datasetId) {
      message.warning('请选择报表数据集');
      return false;
    }

    const code = form.code.trim() || nextReportCode();
    const isCreate = form.id === undefined;
    const params: ReportDefUpsertParams = {
      id: form.id,
      code,
      name,
      categoryId: form.categoryId,
      mode,
      viewConfig,
      description: form.description,
      status: form.status,
      priority: form.priority,
    };
    // 大屏报表不强制主数据集：有值才提交，避免覆盖历史主数据集
    if (form.datasetId) {
      params.datasetId = form.datasetId;
    }

    saving.value = true;
    try {
      const saved = await upsertReportDefApi(params);
      // 回填生成的编码与 id，避免二次保存重复生成编码
      form.id = saved.reportDef?.id ?? form.id;
      form.code = saved.reportDef?.code ?? code;
      message.success(isCreate ? '新增成功' : '修改成功');
      return true;
    } finally {
      saving.value = false;
    }
  }

  return {
    categoryTree,
    categoryTreeOptions,
    dataSources,
    datasetOptions,
    datasets,
    form,
    isList,
    loading,
    saving,
    screenInitial,
    selectedDataset,
    handleDatasetChange,
    init,
    reset,
    submit,
  };
}
