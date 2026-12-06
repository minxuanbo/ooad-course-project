<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import Modal from './Modal.vue'
import { api } from '../api.ts'
import { errorStatus } from '../lib/http-error.ts'
import { errorText, RequestGeneration } from '../lib/presentation.ts'
import type { Schema } from '../types/contracts'

type Permission = Schema<'PermissionVO'>
const props = defineProps<{ title: string; userId?: number }>()
const emit = defineEmits(['close'])
const generation = new RequestGeneration()
const loading = ref(true)
const error = ref('')
const denied = ref(false)
const items = ref<Permission[]>([])
const kindLabel: Record<Permission['type'], string> = { MENU: '菜单', BUTTON: '按钮', API: '接口' }
/** 按应用分组，同名权限跨应用分别展示；停用应用显式标注状态。 */
const groups = computed(() => {
  const bySystem = new Map<string, { key: string; name: string; enabled: boolean; items: Permission[] }>()
  for (const item of items.value) {
    const key = item.systemCode
    const group = bySystem.get(key) ?? { key, name: item.systemName, enabled: item.systemEnabled, items: [] }
    group.items.push(item)
    bySystem.set(key, group)
  }
  return [...bySystem.values()]
})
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
    if (generation.current(version)) items.value = value
  } catch (e) {
    if (generation.current(version)) {
      items.value = []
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
      <button class="secondary" @click="load">重试</button>
    </p>
    <p v-else-if="!items.length" class="muted">当前没有任何有效权限。</p>
    <div v-else class="permission-groups">
      <section v-for="group in groups" :key="group.key" class="card panel">
        <h3>
          {{ group.name || group.key }}
          <small>{{ group.key }}</small>
          <span class="badge" :class="group.enabled ? 'green' : 'red'">{{ group.enabled ? '启用' : '停用' }}</span>
        </h3>
        <ul class="permission-list">
          <li v-for="item in group.items" :key="item.id">
            <div class="permission-line">
              <strong>{{ item.name }}</strong>
              <small>{{ kindLabel[item.type] }} · {{ item.code }}</small>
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
