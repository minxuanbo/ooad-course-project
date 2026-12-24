<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'
import { api, canRoute } from '../api.ts'
import { queryPath } from '../lib/http-query.ts'
import { errorMessage } from '../lib/http-error.ts'
import { organizationRows, RequestGeneration } from '../lib/presentation.ts'
import type { Schema } from '../types/contracts'
import Pagination from './Pagination.vue'

type Definition = Schema<'RoleConstraintDTO'>
type Scope = NonNullable<Definition['scope']>
type Candidate = { id: number; label: string }
const props = defineProps<{
  relation: Definition['relation']
  labels?: Record<string, string>
}>()
const scope = defineModel<Scope>('scope', { required: true })
const ids = defineModel<number[]>('ids', { required: true })
const emit = defineEmits<{ resolved: [departments: boolean, id: number, label: string] }>()
const target = computed(() => props.relation === 'USER_ROLE' ? '员工' : '角色')
const departments = computed(() => scope.value === 'DEPARTMENT')
const subject = computed(() => departments.value ? '部门' : target.value)
const directory = computed(() => departments.value ? '/departments/tree'
  : props.relation === 'USER_ROLE' ? '/users' : '/roles')
const readable = computed(() => canRoute('GET', directory.value))
const guidance = computed(() => {
  switch (scope.value) {
    case 'DEPARTMENT': return '包含所选部门及其全部下级的员工。员工调动后，按新部门判断。'
    case 'INCLUDE': return '仅检查下方选中的' + target.value + '。'
    case 'EXCLUDE': return '除选中项外，其他' + target.value + '都受约束，包括以后新增的' + target.value + '。'
    default: return '检查所有现有和以后新增的' + target.value + '，包括管理员。'
  }
})

const size = 5
const page = ref(0)
const total = ref(0)
const query = ref('')
const appliedQuery = ref('')
const busy = ref(false)
const error = ref('')
const options = ref<Candidate[]>([])
const names = ref(new Map<number, string>())
const requests = new RequestGeneration()

/** 只向当前规则页回传已选范围的目录名称，避免跨页选择后只能看见编号。 */
watch([ids, names], () => {
  if (props.relation !== 'USER_ROLE' || !readable.value) return
  for (const id of ids.value) {
    const label = names.value.get(id)
    if (label) emit('resolved', departments.value, id, label)
  }
}, { deep: true })

/** 姓名、工号和部门路径仅取自有权读取的目录。未读到的已选项保留原编号。 */
function display(id: number) {
  const label = (readable.value && names.value.get(id)) || props.labels?.[id]
  if (label && props.relation === 'ROLE_PERMISSION') return label + ' #' + id
  return label || subject.value + ' #' + id
}

/** 仅选取显式指定的部门，子树归属由服务端根据最新组织关系判定。 */
async function departmentPage(search: string, next: number) {
  const tree = await api('/departments/tree')
  const path: string[] = []
  const rows = organizationRows(tree).map(node => {
    path.length = node.depth
    path.push(node.name)
    return { id: node.id, label: path.join(' / ') + ' · #' + node.id }
  })
  const matches = rows.filter(item => item.label.toLowerCase().includes(search.toLowerCase()))
  return { items: matches.slice(next * size, (next + 1) * size), total: matches.length, labels: rows }
}

/** 目录分别鉴权，人员和角色只取当前页，避免把整份人员列表下载到浏览器。 */
async function candidates(search: string, next: number) {
  if (departments.value) return departmentPage(search, next)
  const params = { page: next, size, q: search || undefined }
  if (props.relation === 'USER_ROLE') {
    const { items, total } = await api(queryPath('/users', params))
    return { items: items.map(row => ({ id: row.id, label: row.name + ' · ' + row.username })), total }
  }
  const { items, total } = await api(queryPath('/roles', params))
  return { items: items.map(row => ({ id: row.id, label: row.name + ' · ' + row.code })), total }
}

/** 搜索、翻页均保留已选项。切换范围或关闭编辑器后忽略旧响应。 */
async function browse(next: number, search = query.value.trim()) {
  if (scope.value === 'ALL' || !readable.value) return
  const request = requests.next()
  busy.value = true
  error.value = ''
  try {
    const result = await candidates(search, next)
    if (!requests.current(request)) return
    options.value = result.items
    total.value = result.total
    page.value = next
    appliedQuery.value = search
    const available = 'labels' in result ? result.labels : result.items
    for (const option of available) names.value.set(option.id, option.label)
  } catch (reason) {
    if (requests.current(request)) error.value = errorMessage(reason)
  } finally {
    if (requests.current(request)) busy.value = false
  }
}

watch(scope, () => {
  requests.cancel()
  names.value.clear()
  query.value = ''
  options.value = []
  error.value = ''
  busy.value = false
  total.value = 0
  void browse(0)
}, { immediate: true })
onUnmounted(() => requests.cancel())

function remove(id: number) {
  ids.value = ids.value.filter(selected => selected !== id)
}
</script>

<template>
  <section class="scope-picker" aria-label="适用对象">
    <label>适用范围
      <select v-model="scope" @change="ids = []">
        <option value="ALL">全部{{ target }}</option>
        <option value="INCLUDE">仅指定{{ target }}</option>
        <option value="EXCLUDE">排除指定{{ target }}</option>
        <option v-if="relation === 'USER_ROLE'" value="DEPARTMENT">指定部门及下级</option>
      </select>
    </label>
    <p class="muted">{{ guidance }}</p>
    <template v-if="scope !== 'ALL'">
      <section aria-label="已选范围" class="selected-summary">
        <strong>{{ scope === 'EXCLUDE' ? '排除' : '已选' }}{{ subject }}</strong> {{ ids.length }} / 64
        <div v-if="ids.length" class="selected-chips">
          <span v-for="id in ids" :key="id" class="selection-chip">
            {{ display(id) }}
            <button type="button" :aria-label="'移出范围 ' + display(id)" @click="remove(id)">×</button>
          </span>
        </div>
      </section>
      <p v-if="!readable" class="muted">没有读取{{ subject }}目录的权限，已选编号会保留。</p>
      <template v-else>
        <div class="scope-search">
          <input v-model="query" maxlength="100" :aria-label="'搜索' + subject"
            :placeholder="departments ? '部门名称或编号' : relation === 'USER_ROLE' ? '姓名或工号' : '角色名称或编码'"
            @keydown.enter.prevent="browse(0)" />
          <button type="button" class="secondary" :disabled="busy" @click="browse(0)">查找</button>
        </div>
        <p v-if="busy" role="status">正在查询{{ subject }}…</p>
        <p v-else-if="error" class="error" role="alert">{{ error }}</p>
        <p v-else-if="!options.length" class="muted">暂无匹配的{{ subject }}。</p>
        <div v-else class="candidate-list">
          <label v-for="option in options" :key="option.id">
            <input v-model="ids" type="checkbox" :value="option.id"
              :disabled="ids.length >= 64 && !ids.includes(option.id)" />
            {{ option.label }}
          </label>
        </div>
        <Pagination v-if="total > size && !error" :page="page" :size="size" :total="total" :busy="busy"
          @change="browse($event, appliedQuery)" />
      </template>
    </template>
  </section>
</template>

<style scoped>
.scope-picker { min-width: 0; overflow-wrap: anywhere; }
.scope-picker .muted { margin: 8px 0 12px; font-size: 13px; }
.selected-summary { font-size: 13px; padding: 10px 12px; }
.selected-chips { max-height: 90px; }
.selection-chip { max-width: 100%; }
.scope-search { display: flex; gap: 8px; margin-block: 12px; }
.scope-search input { flex: 1; }
.candidate-list label { font-size: 13px; padding: 8px 12px; }
.candidate-list label:last-child { border-bottom: none; }
.scope-picker :deep(.pagination) { padding: 12px 0 0; font-size: 12px; flex-wrap: wrap; }
</style>
