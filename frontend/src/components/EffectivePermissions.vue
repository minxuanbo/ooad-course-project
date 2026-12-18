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
    if (menu && menu.detail === item.code) {
      supportingReads.push({ item, menuCode: menu.code })
      continue
    }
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

/** 离开页面或关闭抽屉时丢弃旧请求。 */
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
      <section v-if="details.roles.length" class="card panel" aria-label="已授角色">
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
      <section v-for="group in groups" :key="group.id" class="card panel">
        <h3>
          {{ group.name }}
          <small>{{ group.code }}</small>
          <span class="badge" :class="group.enabled && group.connectionStatus === 'CONNECTED' ? 'green' : 'red'">
            {{ !group.enabled ? '停用' : group.connectionStatus === 'CONNECTED' ? '启用' : '待接入' }}
          </span>
        </h3>
        <p v-if="!group.items.length" class="muted">该应用当前没有有效权限。</p>
        <ul class="permission-list">
          <li v-for="item in group.items" :key="item.code">
            <div class="permission-line">
              <strong>{{ item.name }}</strong>
              <small>{{ permissionKind(item) }} · {{ item.code }}</small>
            </div>
            <div class="permission-sources">
              <span class="muted">来源：</span>
              <span
                v-for="source in item.sources"
                :key="`${source.assignedRoleId}-${source.roleId}`"
                class="badge"
                :class="source.roleEnabled ? 'blue' : 'red'"
              >
                <template v-if="source.inherited">{{ source.assignedRoleName }} 继承 {{ source.roleName }}</template>
                <template v-else><span>{{ source.roleName }}</span> · 直接</template>
              </span>
              <span v-if="!item.sources.length" class="muted">—</span>
            </div>
          </li>
        </ul>
      </section>
    </div>
  </section>
</template>
<style scoped>
h3 {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin: 0 0 12px;
  font-size: 14px;
}
h3 small {
  color: #94a4bc;
  font-size: 11px;
  font-weight: 400;
}
.permission-groups {
  display: grid;
  gap: 14px;
}
.permission-list {
  display: grid;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.permission-line {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 10px;
}
.permission-line small {
  color: #94a4bc;
  font-size: 11px;
}
.permission-sources {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
}
.permission-sources .badge {
  font-size: 11px;
}
</style>
