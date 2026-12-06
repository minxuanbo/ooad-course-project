<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import Modal from './Modal.vue'
import { api } from '../api.ts'
import { errorStatus } from '../lib/http-error.ts'
import { errorText, RequestGeneration } from '../lib/presentation.ts'
import type { ApiData, Schema } from '../types/contracts'

type Permission = Schema<'PermissionVO'>
const props = defineProps<{ title: string; userId?: number }>()
const emit = defineEmits(['close'])
const generation = new RequestGeneration()
const loading = ref(true)
const error = ref('')
const denied = ref(false)
const details = ref<ApiData<'/me/permissions', 'GET'> | null>(null)
const kindLabel: Record<Permission['type'], string> = {
  MENU: '菜单',
  BUTTON: '按钮',
  API: '接口',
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
    items: (bySystem.get(system.id) ?? []).sort((left, right) => Number(right.login) - Number(left.login)),
  }))
})

/** 丢弃弹窗关闭后到达的旧请求。 */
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
  <Modal :title="title" drawer @close="emit('close')">
    <p class="muted">按应用组织登录、菜单和按钮权限，取当前有效角色的去重并集，并显示每一项的来源角色及状态。</p>
    <p v-if="loading" role="status">正在读取有效权限…</p>
    <p v-else-if="error" class="error" role="alert">
      {{ denied ? '当前没有查看该人员有效权限的权限。' : error }}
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
          <li v-for="item in group.items" :key="item.id">
            <div class="permission-line">
              <strong>{{ item.name }}</strong>
              <small>{{ item.login ? '登录资格' : kindLabel[item.type] }} · {{ item.code }}</small>
            </div>
            <div class="permission-sources">
              <span class="muted">来源：</span>
              <span
                v-for="source in item.sources"
                :key="source.roleId"
                class="badge"
                :class="source.roleEnabled ? 'blue' : 'red'"
              >
                {{ source.roleName }}{{ source.roleEnabled ? '' : ' · 停用' }}
              </span>
              <span v-if="!item.sources.length" class="muted">—</span>
            </div>
          </li>
        </ul>
      </section>
    </div>
    <footer class="dialog-actions">
      <button class="secondary" @click="emit('close')">关闭</button>
    </footer>
  </Modal>
</template>
<style scoped>
h3 {
  display: flex;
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
