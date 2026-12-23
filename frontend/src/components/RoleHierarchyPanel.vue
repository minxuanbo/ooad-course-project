<script setup lang="ts">
import ActionError from './ActionError.vue'
import { isConflict } from '../lib/http-error.ts'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { api, canRoute, notify, refreshSession, session } from '../api.ts'
import { errorStatus } from '../lib/http-error.ts'
import { queryPath } from '../lib/http-query.ts'
import { errorText, RequestGeneration } from '../lib/presentation.ts'
import type { Role, Schema } from '../types/contracts'
import Modal from './Modal.vue'
import Pagination from './Pagination.vue'

type Parent = Schema<'RoleHierarchyParentVO'>
const props = defineProps<{ role: Role }>()
const emit = defineEmits<{ close: [] }>()
const template = '/roles/{id}/parents'
const path = `/roles/${props.role.id}/parents` as const
const loaded = ref(false)
const loading = ref(false)
const saving = ref(false)
const selected = ref(new Map<number, Parent>())
const savedIds = ref<number[]>([])
const indirect = ref<Parent[]>([])
const loadError = ref('')
const saveError = ref<unknown>('')
const denied = ref(false)
const confirmSave = ref(false)
const rows = ref<Role[]>([])
const q = ref('')
const total = ref(0)
const page = ref(0)
const size = 6
const searching = ref(false)
const searchError = ref('')
const reading = new RequestGeneration()
const searchingPage = new RequestGeneration()
const writable = computed(() => !denied.value && canRoute('PUT', template, true)
  && session.me?.user.managementLevel === 5)
const changed = computed(() => selected.value.size !== savedIds.value.length
  || savedIds.value.some(id => !selected.value.has(id)))

/** 保存前须成功读到完整的直接关系，单页候选不会覆盖已选集合。 */
async function load() {
  const version = reading.next()
  loading.value = true
  loadError.value = ''
  try {
    const result = await api(path)
    if (!reading.current(version)) return
    selected.value = new Map(result.parents.map(parent => [parent.id, parent]))
    savedIds.value = result.parents.map(parent => parent.id)
    indirect.value = result.ancestors.filter(parent => !selected.value.has(parent.id))
    loaded.value = true
    if (writable.value) void search(0)
  } catch (error) {
    if (reading.current(version)) {
      loaded.value = false
      loadError.value = errorText(error)
    }
  } finally {
    if (reading.current(version)) loading.value = false
  }
}

/** 列表在原角色查询上分页，勾选以 ID 跨页保留。 */
async function search(next: number) {
  if (!writable.value) return
  const version = searchingPage.next()
  searching.value = true
  searchError.value = ''
  try {
    const result = await api(queryPath('/roles', { page: next, size, q: q.value.trim() }))
    if (searchingPage.current(version)) {
      rows.value = result.items
      total.value = result.total
      page.value = next
    }
  } catch (error) {
    if (searchingPage.current(version)) {
      rows.value = []
      searchError.value = errorText(error)
    }
  } finally {
    if (searchingPage.current(version)) searching.value = false
  }
}

/** 已选列表和候选复选框使用同一草稿。 */
function choose(role: Parent, checked: boolean) {
  if (!writable.value || saving.value || role.id === props.role.id) return
  confirmSave.value = false
  saveError.value = ''
  if (checked) selected.value.set(role.id, role)
  else selected.value.delete(role.id)
}

/** 明确确认会影响正在使用此角色的员工。出错时保留草稿。 */
async function save() {
  if (!loaded.value || !writable.value || !changed.value || saving.value) return
  if (!confirmSave.value) {
    confirmSave.value = true
    return
  }
  saving.value = true
  saveError.value = ''
  try {
    await api(path, 'PUT', { ids: [...selected.value.keys()] })
    emit('close')
    notify('角色继承已保存。')
    await refreshSession()
  } catch (error) {
    saveError.value = error
    denied.value = errorStatus(error) === 403
    confirmSave.value = false
  } finally {
    saving.value = false
  }
}

onMounted(load)
onUnmounted(() => {
  reading.cancel()
  searchingPage.cancel()
})
</script>

<template>
  <Modal :title="`${role.name} · 角色继承`" :busy="saving" @close="emit('close')">
    <ActionError :error="saveError" title="角色继承保存失败" />
    <p v-if="loading" role="status">正在读取角色继承…</p>
    <p v-else-if="loadError" class="error" role="alert">
      {{ loadError }}
      <button class="secondary" @click="load">重试</button>
    </p>
    <template v-else-if="loaded">
      <p class="muted">该角色可获得父角色的权限。管理等级和人员范围仍按直接持有角色计算。</p>
      <section aria-label="直接父角色">
        <h3>直接父角色</h3>
        <p v-if="!selected.size" class="muted">无直接父角色。</p>
        <ul v-else class="hierarchy-roles">
          <li v-for="parent in selected.values()" :key="parent.id"
            :class="{ 'conflict-item': isConflict(saveError, 'USER_ROLE', parent.id) }">
            <span>{{ parent.name }} · {{ parent.code }}{{ parent.enabled ? '' : ' · 停用' }}</span>
            <button v-if="writable" class="text-button" :disabled="saving"
              :aria-label="`移除 ${parent.name}`" @click="choose(parent, false)">移除</button>
          </li>
        </ul>
      </section>
      <section v-if="indirect.length" aria-label="已保存的上层来源">
        <h3>已保存的上层来源</h3>
        <ul class="hierarchy-roles">
          <li v-for="parent in indirect" :key="parent.id"
            :class="{ 'conflict-item': isConflict(saveError, 'USER_ROLE', parent.id) }">
            {{ parent.name }} · {{ parent.code }}{{ parent.enabled ? '' : ' · 停用' }}
          </li>
        </ul>
      </section>
      <section v-if="writable" aria-label="候选父角色">
        <h3>候选父角色</h3>
        <form class="hierarchy-search" @submit.prevent="search(0)">
          <input v-model="q" aria-label="搜索父角色" placeholder="角色名称或编码" maxlength="100"
            :disabled="saving" />
          <button class="secondary" :disabled="saving || searching">搜索</button>
        </form>
        <p v-if="searching" role="status">正在查询角色…</p>
        <p v-else-if="searchError" class="error" role="alert">
          {{ searchError }}
          <button class="secondary" @click="search(page)">重试</button>
        </p>
        <ul v-else class="hierarchy-roles">
          <li v-for="candidate in rows.filter(item => item.id !== role.id)" :key="candidate.id"
            :class="{ 'conflict-item': isConflict(saveError, 'USER_ROLE', candidate.id) }">
            <label>
              <input type="checkbox" :checked="selected.has(candidate.id)" :disabled="saving"
                @change="choose(candidate, ($event.target as HTMLInputElement).checked)" />
              {{ candidate.name }} · {{ candidate.code }}{{ candidate.enabled ? '' : ' · 停用' }}
            </label>
          </li>
        </ul>
        <Pagination :page="page" :total="total" :size="size" :busy="searching || saving" @change="search" />
      </section>
    </template>

    <template v-if="(loaded && writable) || saveError" #actions>
      <p v-if="confirmSave" role="status">保存会立即影响持有相关角色的员工。</p>
      <footer class="dialog-actions">
        <button class="secondary" :disabled="saving" @click="emit('close')">取消</button>
        <button v-if="writable" class="primary" :disabled="!changed || saving" @click="save">
          {{ confirmSave ? '确认保存继承' : '保存继承' }}
        </button>
      </footer>
    </template>
  </Modal>
</template>

<style scoped>
section + section {
  margin-top: 20px;
}
.hierarchy-search,
.hierarchy-roles li {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.hierarchy-search input {
  flex: 1 1 200px;
  min-width: 0;
  width: auto;
}
.hierarchy-roles {
  padding: 0;
  list-style: none;
}
.hierarchy-roles li {
  padding: 6px 0;
}
.hierarchy-roles label {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  overflow-wrap: anywhere;
}
.hierarchy-roles input {
  flex: none;
}
</style>
