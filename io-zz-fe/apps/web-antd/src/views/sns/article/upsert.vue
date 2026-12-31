<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  SnsAccountDTO,
  SnsArticleContentType,
  SnsArticlePlatform,
  SnsArticleUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import ImageUploader from '#/components/uploader/ImageUploader.vue';

import {
  getSnsAccountListApi,
  getSnsArticleContentTypeOptions,
  getSnsArticleDetailApi,
  SNS_ARTICLE_CONTENT_TYPE_OPTIONS,
  upsertSnsArticleApi,
} from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const detailFailed = ref(false);
const accountFailed = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  accountId?: number;
  content: string;
  contentType: SnsArticleContentType;
  coverUrl: string;
  id?: number;
  title: string;
}>({
  accountId: undefined,
  contentType: 'TEXT',
  title: '',
  content: '',
  coverUrl: '',
});

/** 平台差异字段：微信图文摘要 / 永久封面素材，小红书图片 / 话题 */
const extForm = reactive({
  digest: '',
  images: '',
  thumbMediaId: '',
  topics: '',
});

const accountOptions = ref<SnsAccountDTO[]>([]);
const contentTypeOptions = ref<WebOption[]>(SNS_ARTICLE_CONTENT_TYPE_OPTIONS);

const selectedAccount = computed(() =>
  accountOptions.value.find((item) => item.id === editForm.accountId),
);
const platform = computed<SnsArticlePlatform | undefined>(
  () => selectedAccount.value?.platform,
);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  accountId: [{ required: true, message: '请选择所属账号', trigger: 'change' }],
  contentType: [
    { required: true, message: '请选择正文格式', trigger: 'change' },
  ],
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
};

function resetForm() {
  editForm.id = undefined;
  editForm.accountId = undefined;
  editForm.contentType = 'TEXT';
  editForm.title = '';
  editForm.content = '';
  editForm.coverUrl = '';
  extForm.digest = '';
  extForm.thumbMediaId = '';
  extForm.images = '';
  extForm.topics = '';
}

function splitList(value: string): string[] {
  return value
    .split(/[,，\n]/)
    .map((item) => item.trim())
    .filter(Boolean);
}

function extText(value: unknown): string {
  if (value === undefined || value === null) return '';
  return Array.isArray(value) ? value.join(', ') : String(value);
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    detailFailed.value = false;
    accountFailed.value = false;
    resetForm();
    loading.value = true;
    try {
      const [accounts, contentTypes, detail] = await Promise.all([
        getSnsAccountListApi({ limitSize: 200 }).catch(() => {
          accountFailed.value = true;
          return [];
        }),
        getSnsArticleContentTypeOptions().catch(
          () => SNS_ARTICLE_CONTENT_TYPE_OPTIONS,
        ),
        isEdit.value
          ? getSnsArticleDetailApi(id as number).catch(() => null)
          : Promise.resolve(null),
      ]);
      accountOptions.value = accounts ?? [];
      contentTypeOptions.value = contentTypes;
      if (isEdit.value && !detail) {
        detailFailed.value = true;
        message.error('文章详情加载失败，暂不能保存');
        return;
      }
      if (!detail) {
        return;
      }
      editForm.id = detail.id;
      editForm.accountId = detail.accountId;
      editForm.contentType = detail.contentType ?? 'TEXT';
      editForm.title = detail.title ?? '';
      editForm.content = detail.content ?? '';
      editForm.coverUrl = detail.coverUrl ?? '';
      const ext = detail.ext ?? {};
      extForm.digest = extText(ext.digest);
      extForm.thumbMediaId = extText(ext.thumbMediaId);
      extForm.images = extText(ext.images);
      extForm.topics = extText(ext.topics);
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
async function submit(): Promise<boolean> {
  if (isEdit.value && detailFailed.value) {
    message.error('文章详情加载失败，暂不能保存');
    return false;
  }
  if (isEdit.value && accountFailed.value) {
    message.error('账号列表加载失败，暂不能保存');
    return false;
  }
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const ext: Record<string, unknown> = {};
    if (platform.value === 'WECHAT') {
      if (extForm.digest.trim()) ext.digest = extForm.digest.trim();
      if (extForm.thumbMediaId.trim())
        ext.thumbMediaId = extForm.thumbMediaId.trim();
    } else if (platform.value === 'XIAOHONGSHU') {
      const images = splitList(extForm.images);
      const topics = splitList(extForm.topics);
      if (images.length > 0) ext.images = images;
      if (topics.length > 0) ext.topics = topics;
    }
    const params: SnsArticleUpsertParams = {
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
      accountId: editForm.accountId as number,
      contentType: editForm.contentType,
      title: editForm.title.trim(),
      content: editForm.content,
      coverUrl: editForm.coverUrl,
    };
    if (Object.keys(ext).length > 0) {
      params.ext = ext;
    } else if (isEdit.value) {
      // 平台扩展清空：按实体属性名显式置空，不传表示不修改
      params.updateNullFields = ['ext'];
    }
    await upsertSnsArticleApi(params);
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
      message="SNS 文章说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>
            所属账号（及平台）创建后不可修改；仅草稿与发布失败的文章可编辑。
          </li>
          <li>
            平台文章 ID / 发布时间 /
            发布状态由发布流程回写，列表「发布」按钮触发。
          </li>
          <li>
            微信图文发布需先在扩展字段配置永久封面素材 ID（thumb_media_id）。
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
      <Form.Item label="所属账号" name="accountId">
        <Select
          v-model:value="editForm.accountId"
          :disabled="isEdit"
          :options="
            accountOptions.map((item) => ({
              label: item.nickname || item.platformAccountId,
              value: item.id,
            }))
          "
          placeholder="请选择所属账号"
        />
      </Form.Item>
      <Form.Item label="标题" name="title">
        <Input v-model:value="editForm.title" placeholder="请输入文章标题" />
      </Form.Item>
      <Form.Item label="正文格式" name="contentType">
        <Select
          v-model:value="editForm.contentType"
          :options="
            contentTypeOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择正文格式"
        />
      </Form.Item>
      <Form.Item label="封面" name="coverUrl">
        <ImageUploader
          v-model="editForm.coverUrl"
          biz-type="sns-article-cover"
          crop-aspect-ratio="16:9"
          tip="上传后按 16:9 裁剪，清空封面直接移除图片"
          upload-text="上传封面"
        />
      </Form.Item>
      <Form.Item label="正文" name="content">
        <Input.TextArea
          v-model:value="editForm.content"
          :auto-size="{ minRows: 10, maxRows: 24 }"
          placeholder="请输入正文，格式与上方「正文格式」保持一致"
        />
      </Form.Item>
      <template v-if="platform === 'WECHAT'">
        <Form.Item label="图文摘要" name="digest">
          <Input
            v-model:value="extForm.digest"
            placeholder="选填，微信图文摘要"
          />
        </Form.Item>
        <Form.Item label="封面素材ID" name="thumbMediaId">
          <Input
            v-model:value="extForm.thumbMediaId"
            placeholder="微信永久封面素材 media_id"
          />
          <template #extra>
            <span class="text-xs text-text-tertiary"
              >微信发布必填，需先在公众号素材库上传永久图片素材</span
            >
          </template>
        </Form.Item>
      </template>
      <template v-else-if="platform === 'XIAOHONGSHU'">
        <Form.Item label="图片地址" name="images">
          <Input.TextArea
            v-model:value="extForm.images"
            :auto-size="{ minRows: 2, maxRows: 6 }"
            placeholder="多个地址用逗号分隔"
          />
        </Form.Item>
        <Form.Item label="话题" name="topics">
          <Input
            v-model:value="extForm.topics"
            placeholder="多个话题用逗号分隔"
          />
        </Form.Item>
      </template>
    </Form>
  </Spin>
</template>
