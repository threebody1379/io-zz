<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GenderType,
  MineAccountDTO,
  OssUploadResp,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { preferences } from '@vben/preferences';

import { Avatar, Button, Form, Input, message, Modal, Select, Space, Spin, Tag } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  GENDER_OPTIONS,
  getMineUserApi,
  getAccountGenderOptions,
  updateMineBasicApi,
} from '#/api';
import { useAuthStore } from '#/store';
import { formatDateTime } from '#/utils/time';

import CropBackendUploader from '#/components/uploader/CropBackendUploader.vue';

/** /mine 返回的当前登录用户信息 */
const mineUser = ref<null | MineAccountDTO>(null);
const loading = ref(false);

/** 是否处于基本信息编辑态 */
const editing = ref(false);
/** 保存中：禁用表单操作，避免重复提交 */
const saving = ref(false);

const authStore = useAuthStore();

/** 基本信息编辑表单（仅昵称/性别/头像可改） */
const editFormRef = ref();
const editForm = reactive<{
  avatar?: string;
  gender?: GenderType;
  nickName?: string;
}>({
  avatar: undefined,
  gender: undefined,
  nickName: undefined,
});

/** 头像预览：编辑值优先，其次后端值，最后回落系统默认头像 */
const avatarPreview = computed(
  () =>
    editForm.avatar || mineUser.value?.avatar || preferences.app.defaultAvatar,
);

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  nickName: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
}));

/** 性别下拉（web-options genders 优先，内置字典兜底） */
const genderOptions = ref<WebOption[]>([...GENDER_OPTIONS]);
const genderSelectOptions = computed(() =>
  genderOptions.value.map((item) => ({ label: item.name, value: item.code })),
);

/** 头像上传弹窗（不指定 OSS 桶，由后端默认处理） */
const avatarUploadOpen = ref(false);

/** 性别 → 文本 */
function genderText(gender?: GenderType) {
  return (
    GENDER_OPTIONS.find((item) => item.code === gender)?.name ?? gender ?? '-'
  );
}

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/** 所属机构名称（/mine 附带 org 对象，优先用后端机构名） */
function orgText(user: MineAccountDTO): string {
  return user.org?.name || (user.orgId ? `#${user.orgId}` : '-');
}

/** 进入编辑态：以当前用户资料回填表单 */
function startEdit() {
  editForm.nickName = mineUser.value?.nickName ?? '';
  editForm.gender = mineUser.value?.gender;
  editForm.avatar = mineUser.value?.avatar ?? '';
  editing.value = true;
}

/** 取消编辑：丢弃未保存的改动 */
function cancelEdit() {
  editing.value = false;
}

/**
 * 头像上传成功：取后端返回的访问 URL 作为新头像
 * @description 仅在保存后生效，未取到地址时保持原头像不变
 */
function handleAvatarUploaded(resp: OssUploadResp) {
  const url = resp?.url?.trim();
  if (!url) {
    message.warning('未获取到文件访问地址，请重新上传');
    return;
  }
  editForm.avatar = url;
  avatarUploadOpen.value = false;
}

/** 保存基本信息：提交昵称/性别/头像，并同步全局登录态 */
async function saveEdit() {
  try {
    await editFormRef.value?.validate();
  } catch {
    // 校验未通过，阻止提交
    return;
  }
  // required 规则挡不住纯空格，此处再做一次空白归一化
  const nickName = editForm.nickName?.trim();
  if (!nickName) {
    message.warning('请输入昵称');
    return;
  }
  saving.value = true;
  try {
    await updateMineBasicApi({
      avatar: editForm.avatar?.trim() || undefined,
      gender: editForm.gender,
      nickName,
    });
    message.success('保存成功');
    editing.value = false;
    if (mineUser.value) {
      mineUser.value = {
        ...mineUser.value,
        avatar: editForm.avatar,
        gender: editForm.gender,
        nickName,
      };
    }
    // 重新拉取 /mine 刷新全局用户态，右上角头像/昵称与左侧资料卡同步更新
    await authStore.fetchUserInfo();
  } catch {
    // 失败原因由 requestClient 错误拦截器统一提示
  } finally {
    saving.value = false;
  }
}

onMounted(async () => {
  loading.value = true;
  try {
    mineUser.value = await getMineUserApi();
    getAccountGenderOptions().then((options) => {
      genderOptions.value = options;
    });
  } catch {
    message.error('个人信息加载失败');
  } finally {
    loading.value = false;
  }
});
</script>
<template>
  <Spin :spinning="loading">
    <div v-if="mineUser" class="max-w-3xl">
      <!-- 基本信息（昵称/性别/头像可编辑） -->
      <section>
        <div class="mb-3 flex items-center justify-between">
          <div class="flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">基本信息</span>
          </div>
          <Button
            v-if="!editing"
            size="small"
            type="link"
            @click="startEdit"
          >
            编辑
          </Button>
        </div>

        <!-- 编辑态：昵称/性别/头像可改，其余字段只读展示 -->
        <Form
          v-if="editing"
          ref="editFormRef"
          :label-col="{ span: 4 }"
          :model="editForm"
          :rules="editRules"
          :wrapper-col="{ span: 18 }"
        >
          <Form.Item label="用户名">
            <span class="text-sm">{{ mineUser.accountName }}</span>
          </Form.Item>
          <Form.Item label="头像" name="avatar">
            <div class="flex items-center gap-3">
              <Avatar :size="56" :src="avatarPreview" />
              <Button size="small" @click="avatarUploadOpen = true">
                更换头像
              </Button>
              <span class="text-xs text-muted-foreground">
                上传后获得访问地址，保存时提交
              </span>
            </div>
          </Form.Item>
          <Form.Item label="昵称" name="nickName">
            <Input
              v-model:value="editForm.nickName"
              :maxlength="64"
              placeholder="请输入昵称"
            />
          </Form.Item>
          <Form.Item label="性别" name="gender">
            <Select
              v-model:value="editForm.gender"
              :options="genderSelectOptions"
              allow-clear
              placeholder="请选择性别"
            />
          </Form.Item>
          <Form.Item label="状态">
            <Tag
              v-if="mineUser.status"
              :color="mineUser.status === 'ENABLE' ? 'success' : 'error'"
            >
              {{ statusText(mineUser.status) }}
            </Tag>
            <span v-else>-</span>
          </Form.Item>
          <Form.Item label="手机号">
            <span class="text-sm">{{ mineUser.phone || '-' }}</span>
          </Form.Item>
          <Form.Item label="邮箱">
            <span class="text-sm">{{ mineUser.email || '-' }}</span>
          </Form.Item>
          <Form.Item :wrapper-col="{ offset: 4 }">
            <Space>
              <Button :loading="saving" type="primary" @click="saveEdit">
                保存
              </Button>
              <Button :disabled="saving" @click="cancelEdit">取消</Button>
            </Space>
          </Form.Item>
        </Form>

        <!-- 只读态 -->
        <div v-else class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">用户名</div>
            <div class="mt-1 break-all text-sm">{{ mineUser.accountName }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">昵称</div>
            <div class="mt-1 break-all text-sm">
              {{ mineUser.nickName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">性别</div>
            <div class="mt-1 text-sm">{{ genderText(mineUser.gender) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <template v-if="mineUser.status">
                <Tag
                  :color="mineUser.status === 'ENABLE' ? 'success' : 'error'"
                >
                  {{ statusText(mineUser.status) }}
                </Tag>
              </template>
              <template v-else>-</template>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">手机号</div>
            <div class="mt-1 break-all text-sm">{{ mineUser.phone || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">邮箱</div>
            <div class="mt-1 break-all text-sm">{{ mineUser.email || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 组织与角色 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">组织与角色</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">所属机构</div>
            <div class="mt-1 break-all text-sm">{{ orgText(mineUser) }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">岗位</div>
            <div class="mt-1">
              <template v-if="mineUser.posts?.length">
                <div class="flex flex-wrap gap-1">
                  <Tag v-for="post in mineUser.posts" :key="post.code ?? post.id" color="cyan">
                    {{ post.name }}
                  </Tag>
                </div>
              </template>
              <template v-else>-</template>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">角色</div>
            <div class="mt-1">
              <template v-if="mineUser.roles?.length">
                <div class="flex flex-wrap gap-1">
                  <Tag v-for="role in mineUser.roles" :key="role.id" color="purple">
                    {{ role.name }}
                  </Tag>
                </div>
              </template>
              <template v-else>-</template>
            </div>
          </div>
        </div>
      </section>

      <!-- 账号信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">账号信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(mineUser.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最后修改时间</div>
            <div class="mt-1 text-sm">
              {{ formatDateTime(mineUser.modifyTime) }}
            </div>
          </div>
        </div>
      </section>
    </div>

    <!-- 头像上传：复用通用上传组件，成功后回填访问 URL -->
    <Modal
      v-model:open="avatarUploadOpen"
      :footer="null"
      destroy-on-close
      title="更换头像"
      width="620px"
    >
      <!-- 选择图片后先按 1:1 裁剪，裁剪结果再上传；未指定 OSS 桶时由后端默认处理 -->
      <CropBackendUploader
        allow-no-bucket
        biz-type="avatar"
        crop-aspect-ratio="1:1"
        @success="handleAvatarUploaded"
      />
    </Modal>
  </Spin>
</template>
