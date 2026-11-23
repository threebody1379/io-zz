<script setup lang="ts">
import type { AccountDTO, EnableStatus, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  ENABLE_STATUS_OPTIONS,
  getAccountDetailApi,
  getPersonDetailApi,
  getPersonGenderOptions,
  getPersonIdTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 领域对象：由 domainType 决定具体类型，当前仅人员主档 */
type DomainPerson = Awaited<ReturnType<typeof getPersonDetailApi>>;

/** 需要展示详情的账号 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | AccountDTO>(null);
/** 按 domainType + domainId 反查到的业务对象 */
const domainData = ref<null | DomainPerson>(null);
const loading = ref(false);
const domainLoading = ref(false);

/** 字典兜底为空时，code 原样展示 */
const genderOptions = ref<WebOption[]>([]);
const idTypeOptions = ref<WebOption[]>([]);

const DOMAIN_TYPE_TEXT: Record<string, string> = {
  EMPLOYEE: '企业内部员工',
};

function domainTypeText(type?: AccountDTO['domainType']) {
  return (type && DOMAIN_TYPE_TEXT[type]) || type || '-';
}

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

/**
 * 按 domainType 调用对应接口反查业务对象
 * @description EMPLOYEE 走 /mdm/person/detail；后续新增领域类型在此扩展分支。
 * 关联对象加载失败只隐藏对应字段，不阻断账号详情本身。
 */
async function loadDomainData(account: AccountDTO) {
  domainData.value = null;
  const { domainType, domainId } = account;
  if (domainId === undefined || domainId === null) {
    return;
  }
  if (domainType === 'EMPLOYEE') {
    domainLoading.value = true;
    try {
      domainData.value = await getPersonDetailApi(domainId);
    } catch {
      // 人员主数据不可用时保持为空，页面展示 '-'
    } finally {
      domainLoading.value = false;
    }
  }
}

watch(
  () => props.id,
  async (id) => {
    domainData.value = null;
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      // 字典走 web-options 缓存，加载失败不影响详情
      getPersonGenderOptions().then((options) => {
        genderOptions.value = options;
      });
      getPersonIdTypeOptions().then((options) => {
        idTypeOptions.value = options;
      });
      // 账号详情只含账号本体与角色，主数据字段按 domainType/domainId 另行反查
      const account = await getAccountDetailApi(id);
      detailData.value = account;
      await loadDomainData(account);
    } catch {
      detailData.value = null;
      domainData.value = null;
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
      <!-- 账号信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">账号信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">用户名</div>
            <div class="mt-1 break-all text-sm">{{ detailData.accountName }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag
                v-if="detailData.status"
                :color="detailData.status === 'ENABLE' ? 'success' : 'error'"
              >
                {{ statusText(detailData.status) }}
              </Tag>
              <span v-else>-</span>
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

      <!-- 关联对象：账号本体不存储这些字段，由 domainType/domainId 反查 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">关联信息</span>
        </div>
        <div class="mb-3 text-xs text-muted-foreground">
          关联类型：{{ domainTypeText(detailData.domainType) }}
        </div>
        <Spin :spinning="domainLoading">
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <template v-if="detailData.domainType === 'EMPLOYEE' && domainData">
              <div>
                <div class="text-xs text-muted-foreground">姓名</div>
                <div class="mt-1 break-all text-sm">{{ domainData.name || '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">工号</div>
                <div class="mt-1 break-all text-sm">{{ domainData.code || '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">性别</div>
                <div class="mt-1 text-sm">
                  {{ optionText(genderOptions, domainData.gender) }}
                </div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">出生日期</div>
                <div class="mt-1 text-sm">{{ domainData.birthday || '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">手机号</div>
                <div class="mt-1 break-all text-sm">{{ domainData.mobile || '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">邮箱</div>
                <div class="mt-1 break-all text-sm">{{ domainData.email || '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">证件类型</div>
                <div class="mt-1 text-sm">
                  {{ optionText(idTypeOptions, domainData.idType) }}
                </div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">证件号码</div>
                <div class="mt-1 break-all text-sm">{{ domainData.idNo || '-' }}</div>
              </div>
              <div>
                <div class="text-xs text-muted-foreground">人员状态</div>
                <div class="mt-1">
                  <Tag
                    v-if="domainData.status"
                    :color="domainData.status === 'ENABLE' ? 'success' : 'error'"
                  >
                    {{ statusText(domainData.status) }}
                  </Tag>
                  <span v-else>-</span>
                </div>
              </div>
              <div class="col-span-2">
                <div class="text-xs text-muted-foreground">备注</div>
                <div class="mt-1 break-all text-sm">{{ domainData.remark || '-' }}</div>
              </div>
              <div class="col-span-2">
                <div class="text-xs text-muted-foreground">所属组织</div>
                <div class="mt-1">
                  <div v-if="domainData.orgs?.length" class="flex flex-wrap gap-1">
                    <Tag
                      v-for="org in domainData.orgs"
                      :key="org.id"
                      color="cyan"
                    >
                      {{ org.name }}
                    </Tag>
                  </div>
                  <span v-else>-</span>
                </div>
              </div>
              <div class="col-span-2">
                <div class="text-xs text-muted-foreground">岗位</div>
                <div class="mt-1">
                  <div v-if="domainData.posts?.length" class="flex flex-wrap gap-1">
                    <Tag
                      v-for="post in domainData.posts"
                      :key="post.id"
                      color="blue"
                    >
                      {{ post.name }}
                    </Tag>
                  </div>
                  <span v-else>-</span>
                </div>
              </div>
            </template>
            <div v-else-if="!domainLoading" class="col-span-2 text-sm text-muted-foreground">
              暂无可展示的关联对象信息
            </div>
          </div>
        </Spin>
        <div class="mt-4">
          <div class="text-xs text-muted-foreground">角色</div>
          <div class="mt-1">
            <div v-if="detailData.roles?.length" class="flex flex-wrap gap-1">
              <Tag
                v-for="role in detailData.roles"
                :key="role.id"
                color="purple"
              >
                {{ role.name }}
              </Tag>
            </div>
            <span v-else>-</span>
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
