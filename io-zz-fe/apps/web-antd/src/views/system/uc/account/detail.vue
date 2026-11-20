<script setup lang="ts">
import type {
  EnableStatus,
  GenderType,
  MdmOrgTreeNode,
  AccountDTO,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  GENDER_OPTIONS,
  getMdmOrgTreeApi,
  getAccountDetailApi,
  getAccountGenderOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的用户 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | AccountDTO>(null);
const loading = ref(false);

/** 机构树（orgId → 机构名映射候选） */
const orgTree = ref<MdmOrgTreeNode[]>([]);

/** 按机构树递归查找机构名 */
function findOrgName(nodes: MdmOrgTreeNode[], id: number): string | undefined {
  for (const node of nodes) {
    if (node.id === id) {
      return node.name;
    }
    if (node.children?.length) {
      const name = findOrgName(node.children, id);
      if (name) {
        return name;
      }
    }
  }
  return undefined;
}

/** 部门名称文本：优先主数据人员组织，旧账号回退机构树映射 */
function orgNameText(record: AccountDTO): string {
  const names = record.person?.orgs?.map((item) => item.name).filter(Boolean);
  if (names?.length) {
    return names.join('、');
  }
  if (record.orgId === undefined || record.orgId === null) {
    return '-';
  }
  return findOrgName(orgTree.value, record.orgId) ?? `#${record.orgId}`;
}

/** 性别下拉（web-options genders 优先，内置字典兜底） */
const genderOptions = ref<WebOption[]>([...GENDER_OPTIONS]);

/** 性别 → 文本 */
function genderText(gender?: GenderType) {
  return (
    genderOptions.value.find((item) => item.code === gender)?.name ?? gender ?? '-'
  );
}

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    // 性别字典走 web-options（同路径缓存，不会重复请求）
    getAccountGenderOptions().then((options) => {
      genderOptions.value = options;
    });
    loading.value = true;
    try {
      // 候选机构树（orgId → 名称映射），加载失败不影响详情
      if (!orgTree.value.length) {
        orgTree.value = await getMdmOrgTreeApi().catch(() => []);
      }
      // 详情需带出岗位/角色明细（直属部门以单值 orgId 返回）
      detailData.value = await getAccountDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('用户详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 用户信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">用户信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">用户名</div>
            <div class="mt-1 break-all text-sm">{{ detailData.accountName }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">姓名</div>
            <div class="mt-1 break-all text-sm">{{ detailData.nickName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">工号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.person?.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">性别</div>
            <div class="mt-1 text-sm">{{ genderText(detailData.gender) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <template v-if="detailData.status">
                <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
                  {{ statusText(detailData.status) }}
                </Tag>
              </template>
              <template v-else>-</template>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">手机号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.phone || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">邮箱</div>
            <div class="mt-1 break-all text-sm">{{ detailData.email || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 关联信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">关联信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">所属机构</div>
            <div class="mt-1 break-all text-sm">
              {{ orgNameText(detailData) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">岗位</div>
            <div class="mt-1">
              <template v-if="detailData.posts?.length">
                <div class="flex flex-wrap gap-1">
                  <Tag v-for="post in detailData.posts" :key="post.code ?? post.id" color="cyan">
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
              <template v-if="detailData.roles?.length">
                <div class="flex flex-wrap gap-1">
                  <Tag v-for="role in detailData.roles" :key="role.id" color="purple">
                    {{ role.name }}
                  </Tag>
                </div>
              </template>
              <template v-else>-</template>
            </div>
          </div>
        </div>
      </section>

      <!-- 系统信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
