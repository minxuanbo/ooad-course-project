<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { api } from '../api.ts'
import { errorStatus } from '../lib/http-error.ts'
import { errorText, RequestGeneration } from '../lib/presentation.ts'
import { permissionKind, rbacMenuForPermission } from '../lib/permission-tree.ts'
import type { ApiData, Schema } from '../types/contracts'

type Permission = Schema<'PermissionVO'>
const props = defineProps<{ userId?: number }>()
const generation = new RequestGeneration()
const loading = ref(true)
const error = ref('')
const denied = ref(false)
const details = ref<ApiData<'/me/permissions', 'GET'> | null>(null)
/** 合并当前能提供同一菜单入口的授权，独立辅助接口保留自己的来源。 */
function menuItems(items: Permission[], systemCode: string) {
  if (systemCode !== 'rbac') return items
  const result = new Map<string, Permission>()
  const supportingReads: { item: Permission; menuCode: string }[] = []
  const sourceKey = (source: Permission['sources'][number]) =>
    `${source.assignedRoleId ?? source.roleId}-${source.roleId}`

  for (const item of items) {
    const menu = item.login ? undefined : rbacMenuForPermission(item.code)
    const isMenu = item.code === menu?.code && item.type === 'MENU'
    // 独立详情不能单凭来源角色相同推断已被菜单覆盖。
    if (!menu || (!isMenu && item.navigationMenu !== menu.code)) {
      result.set(item.code, item)
      continue
    }
    if (!isMenu && menu.entryRead && item.code !== menu.entryRead) {
      supportingReads.push({ item, menuCode: menu.code })
      continue
    }
    const sources = [...(result.get(menu.code)?.sources ?? []), ...item.sources]
    result.set(menu.code, {
      ...item,
      code: menu.code,
      name: menu.name,
      type: 'MENU',
      sources: [...new Map(sources.map(source => [sourceKey(source), source])).values()],
    })
  }
  for (const { item, menuCode } of supportingReads) {
    const sources = new Set(result.get(menuCode)?.sources.map(sourceKey))
    if (item.sources.some(source => !sources.has(sourceKey(source))) || !sources.size) {
      result.set(item.code, item)
    }
  }
  return [...result.values()]
}

/** 权限按应用分组，应用组包含当前停用项，已授角色状态独立显示。 */
const groups = computed(() => {
  if (!details.value) return []
  const bySystem = new Map<number, Permission[]>()
  for (const item of details.value.permissions) {
    const items = bySystem.get(item.systemId) ?? []
    items.push(item)
    bySystem.set(item.systemId, items)
  }
  return details.value.applications.map((system) => ({
    ...system,
    items: menuItems(bySystem.get(system.id) ?? [], system.code).sort((left, right) => Number(right.login) - Number(left.login)),
  }))
})

/** 离开页面或关闭弹窗时丢弃旧请求。 */
async function load() {
  const version = generation.next()
  loading.value = true
  error.value = ''
  denied.value = false
  try {
    const path = props.userId === undefined
      ? ('/me/permissions' as const)
      : (`/users/${props.userId}/permissions` as const)
    const value = await api(path)
    if (generation.current(version)) details.value = value
  } catch (e) {
    if (generation.current(version)) {
      details.value = null
      error.value = errorText(e)
      denied.value = errorStatus(e) === 403
    }
  } finally {
    if (generation.current(version)) loading.value = false
  }
}
onMounted(load)
onUnmounted(() => generation.cancel())
</script>
<template>
  <section aria-label="权限详情">
    <p v-if="userId !== undefined" class="muted">
      按应用展示有效权限及每项权限的来源角色。
    </p>
    <p v-if="loading" role="status">正在读取有效权限…</p>
    <p v-else-if="error" class="error" role="alert">
      {{ denied && userId !== undefined ? '当前没有查看该人员有效权限的权限。' : error }}
      <button v-if="!denied" class="secondary" @click="load">重试</button>
    </p>
    <div v-else-if="details" class="permission-groups">
      <section v-if="details.roles.length" class="card roles" aria-label="已授角色">
        <h3>已授角色</h3>
        <div class="permission-sources">
          <span
            v-for="role in details.roles"
            :key="role.roleId"
            class="badge"
            :class="role.roleEnabled ? 'blue' : 'red'"
          >
            {{ role.roleName }} · {{ role.roleEnabled ? '启用' : '停用' }}
          </span>
        </div>
      </section>
      <p v-if="!details.permissions.length" class="muted">当前没有任何有效权限。</p>
      <details v-for="group in groups" :key="group.id" class="card application" open>
        <summary>
          <strong>{{ group.name }}</strong>
          <small>{{ group.code }}</small>
          <span class="badge" :class="group.enabled && group.connectionStatus === 'CONNECTED' ? 'green' : 'red'">
            {{ !group.enabled ? '停用' : group.connectionStatus === 'CONNECTED' ? '启用' : '待接入' }}
          </span>
          <span class="total">共 {{ group.items.length }} 项有效权限</span>
        </summary>
        <p v-if="!group.items.length" class="muted">该应用当前没有有效权限。</p>
        <table v-else :aria-label="group.name + '有效权限'">
          <thead>
            <tr>
              <th scope="col">权限名称</th>
              <th scope="col">类型</th>
              <th scope="col">权限编码</th>
              <th scope="col">来源角色</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in group.items" :key="item.code">
              <th scope="row">{{ item.name }}</th>
              <td class="kind">{{ permissionKind(item) }}</td>
              <td class="code">
                <span>{{ item.code }}</span>
                <details>
                  <summary :aria-label="'查看' + item.name + '的权限编码'">{{ permissionKind(item) }}</summary>
                  <code>{{ item.code }}</code>
                </details>
              </td>
              <td class="sources">
                <div class="permission-sources">
                  <span class="source-label">来源</span>
                  <span
                    v-for="source in item.sources"
                    :key="`${source.assignedRoleId ?? source.roleId}-${source.roleId}`"
                    class="badge"
                    :class="source.roleEnabled ? 'blue' : 'red'"
                  >
                    {{ source.inherited ? source.assignedRoleName + ' 继承自 ' + source.roleName : source.roleName }}
                  </span>
                  <span v-if="!item.sources.length" class="muted">—</span>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </details>
    </div>
  </section>
</template>
<style scoped>
.permission-groups {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  container-type: inline-size;
}
.roles,
.application > summary,
.permission-sources {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.roles,
.application > summary {
  padding: 15px 20px;
  font-size: 15px;
}
.roles h3 {
  margin: 0;
  font-size: inherit;
}
summary {
  cursor: pointer;
  color: #243956;
}
summary:focus-visible {
  outline-offset: -3px;
}
.application > summary::after {
  content: '';
  width: 7px;
  height: 7px;
  margin: 0 3px;
  border: solid #7183a1;
  border-width: 0 1.5px 1.5px 0;
  transform: rotate(-45deg);
}
.application[open] > summary::after {
  transform: translateY(-2px) rotate(45deg);
}
.application > summary > strong,
.application > summary > small {
  overflow-wrap: anywhere;
  min-width: 0;
}
.application small,
.total,
.source-label {
  color: #647591;
  font-size: 12px;
}
.total {
  margin-left: auto;
}
.application > p {
  margin: 0 20px 16px;
}
table {
  table-layout: fixed;
  min-width: 0;
  font-size: 13px;
}
thead th {
  background: #f7f9fc;
  color: #5c6e89;
  font-weight: 600;
}
thead th:nth-child(1) { width: 19%; }
thead th:nth-child(2) { width: 12%; }
thead th:nth-child(3) { width: 32%; }
th, td {
  vertical-align: middle;
  padding: 9px 8px 9px 20px;
  white-space: normal;
  overflow-wrap: anywhere;
  border-top: 1px solid #edf0f5;
  border-bottom: 0;
}
tbody th {
  font-weight: 600;
  background: transparent;
  color: #243956;
  font-size: inherit;
}
.code {
  font: 12px/1.5 Consolas, monospace;
}
.code details,
.source-label {
  display: none;
}
.sources { padding-right: 16px; }
.permission-sources { gap: 6px; }
.permission-sources .badge {
  margin: 0;
  white-space: normal;
  overflow-wrap: anywhere;
  max-width: 100%;
  line-height: 1.5;
}
/* 同时适应窄屏页面和宽度受限的人员弹窗。 */
@container (max-width: 760px) {
  .roles, .application > summary { padding: 10px 16px; gap: 6px; }
  table, tbody, .code details { display: block; }
  thead, .kind, .code > span, .total { display: none; }
  .application > summary::after { margin-left: auto; }
  tbody tr {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 3px 8px;
    border-top: 1px solid #edf0f5;
    padding: 7px 16px;
  }
  tbody th, td, .sources { border: 0; padding: 0; }
  .code { text-align: right; max-width: 48cqi; min-width: 0; }
  .code code { display: block; overflow-wrap: anywhere; }
  .code summary { font-family: system-ui, sans-serif; line-height: 1.8; color: #5c6e89; }
  .sources { grid-column: 1 / -1; }
  .source-label { display: inline; }
}
</style>
