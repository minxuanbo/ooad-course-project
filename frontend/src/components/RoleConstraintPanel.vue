<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { api, canRoute, notify, session } from '../api.ts'
import { queryPath } from '../lib/http-query.ts'
import { directorySystemCode, permissionDirectory } from '../lib/permission-tree.ts'
import { RequestGeneration } from '../lib/presentation.ts'
import { errorMessage } from '../lib/http-error.ts'
import type { HttpMethod, Schema, System } from '../types/contracts'
import Modal from './Modal.vue'
import Pagination from './Pagination.vue'

type Rule = Schema<'RoleConstraintVO'>
type Definition = Schema<'RoleConstraintDTO'>
type RuleType = Schema<'RoleConstraintTypeVO'>
type Candidate = { id: number; code: string; name: string }
const emit = defineEmits<{ close: [] }>()
const endpoint = '/role-constraints'
const rulePageSize = 10
const candidatePageSize = 6
const rows = ref<Rule[]>([])
const types = ref<RuleType[]>([])
const page = ref(0)
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const editError = ref('')
const editing = ref<Rule | 'new' | null>(null)
const removal = ref<Rule | null>(null)
const form = ref<Definition>(empty())
const canRead = computed(() => may('GET'))
const kind = computed(() => types.value.find(option => option.code === form.value.type))
const relationLabel = { USER_ROLE: '用户与角色', ROLE_PERMISSION: '角色与权限' }

const candidates = ref<Candidate[]>([])
const permissions = ref<Candidate[]>([])
const systems = ref<System[]>([])
const systemId = ref<number | ''>('')
const candidatePage = ref(0)
const candidateTotal = ref(0)
const search = ref('')
const candidateError = ref('')
const candidateBusy = ref(false)
const labels = ref(new Map<number, string>())
const reading = new RequestGeneration()
const searching = new RequestGeneration()

/** 只有可信根有效五级并持有对应接口权限时显示操作。 */
function may(method: HttpMethod) {
  return session.me?.user.managementLevel === 5 &&
    canRoute(method, method === 'PUT' || method === 'DELETE' ? endpoint + '/{id}' : endpoint, true)
}
const writable = computed(() => editing.value !== null && may(editing.value === 'new' ? 'POST' : 'PUT'))
const visibleCandidates = computed(() => {
  if (form.value.relation === 'USER_ROLE') return candidates.value
  const start = candidatePage.value * candidatePageSize
  return filteredPermissions.value.slice(start, start + candidatePageSize)
})
const filteredPermissions = computed(() => {
  const query = search.value.trim().toLowerCase()
  return permissions.value.filter(item => (item.name + ' ' + item.code).toLowerCase().includes(query))
})

/** 新规则没有隐式成员，类型由服务端注册。 */
function empty(): Definition {
  return { name: '', relation: 'USER_ROLE', type: '', memberIds: [], requiredIds: [] }
}

/** 按稳定编号分页，关闭对话框后取消读取结果。 */
async function load(next = 0) {
  if (!canRead.value) return
  const request = reading.next()
  loading.value = true
  loadError.value = ''
  try {
    const result = await api(queryPath(endpoint, { page: next, size: rulePageSize }))
    if (!reading.current(request)) return
    rows.value = result.items
    types.value = result.types
    page.value = next
    total.value = result.total
  } catch (error) {
    if (reading.current(request)) loadError.value = errorMessage(error)
  } finally {
    if (reading.current(request)) loading.value = false
  }
}

/** 每次打开编辑器都复制已保存关系，读列表不会改写草稿。 */
function edit(rule: Rule | 'new') {
  if (saving.value || !may(rule === 'new' ? 'POST' : 'PUT')) return
  editing.value = rule
  removal.value = null
  editError.value = ''
  labels.value.clear()
  form.value = rule === 'new'
    ? { ...empty(), type: types.value[0]?.code ?? '' }
    : { ...rule.definition, memberIds: [...rule.definition.memberIds],
        requiredIds: [...(rule.definition.requiredIds ?? [])] }
  resetCandidates()
}

/** 只有关系方向变化才清空不再适用的成员编号。 */
function changeRelation() {
  form.value.memberIds = []
  form.value.requiredIds = []
  labels.value.clear()
  resetCandidates()
}

/** 清理类型专有输入，保留仍然适用的主成员。 */
function changeType() {
  form.value.requiredIds = []
  form.value.minimum = undefined
  form.value.maximum = undefined
}

/** 重置候选页并避免切换关系时显示上一次的响应。 */
function resetCandidates() {
  search.value = ''
  permissions.value = []
  candidates.value = []
  systemId.value = ''
  void browse(0)
}

/** 角色走服务端分页，权限按系统树加载并在本地分页。 */
async function browse(next: number) {
  if (!writable.value) return
  const request = searching.next()
  candidateBusy.value = true
  candidateError.value = ''
  try {
    if (form.value.relation === 'USER_ROLE') {
      const result = await api(queryPath('/roles', {
        page: next, size: candidatePageSize, q: search.value.trim(),
      }))
      if (!searching.current(request)) return
      candidates.value = result.items
      candidateTotal.value = result.total
      remember(result.items)
    } else {
      if (!canRoute('GET', '/permissions/tree', true)) {
        throw Error('当前账号没有读取权限目录的权限。')
      }
      if (canRoute('GET', '/systems', true) && !systems.value.length) {
        const available = await api('/systems')
        if (!searching.current(request)) return
        systems.value = available
      }
      if (!systemId.value) systemId.value = systems.value[0]?.id ?? ''
      if (!permissions.value.length) {
        const tree = await api(queryPath('/permissions/tree', {
          systemId: systemId.value || undefined,
        }))
        if (!searching.current(request)) return
        permissions.value = permissionDirectory(tree, directorySystemCode(systemId.value, systems.value))
        remember(permissions.value)
      }
    }
    candidatePage.value = next
  } catch (error) {
    if (searching.current(request)) candidateError.value = errorMessage(error)
  } finally {
    if (searching.current(request)) candidateBusy.value = false
  }
}

/** 在搜索和候选翻页之间保留已选名称及编码。 */
function remember(items: Candidate[]) {
  for (const item of items) labels.value.set(item.id, item.name + ' · ' + item.code)
}

/** 触发成员与共现所需成员互斥，最多各保留 64 项。 */
function choose(id: number, required: boolean) {
  if (!writable.value || saving.value) return
  const key = required ? 'requiredIds' : 'memberIds'
  const other = required ? 'memberIds' : 'requiredIds'
  const selected = form.value[key] ?? []
  if (selected.includes(id)) {
    form.value[key] = selected.filter(member => member !== id)
  } else if (selected.length < 64) {
    form.value[key] = [...selected, id]
    form.value[other] = (form.value[other] ?? []).filter(member => member !== id)
  }
}

/** 保存完整定义，失败保留用户的选择和输入。 */
async function save() {
  const target = editing.value
  if (target === null || !writable.value || !kind.value || saving.value) return
  const payload: Definition = {
    ...form.value,
    name: form.value.name.trim(),
    minimum: typeof form.value.minimum === 'number' ? form.value.minimum : undefined,
    maximum: typeof form.value.maximum === 'number' ? form.value.maximum : undefined,
  }
  if (!payload.memberIds.length || (kind.value.prerequisites && !payload.requiredIds?.length)) {
    editError.value = '请选择本规则所需的成员。'
    return
  }
  saving.value = true
  editError.value = ''
  try {
    if (target === 'new') await api(endpoint, 'POST', payload)
    else await api(`/role-constraints/${target.id}`, 'PUT', payload)
    cancelEdit()
    await load(target === 'new' ? Math.floor(total.value / rulePageSize) : page.value)
    notify('授权约束已保存。')
  } catch (error) {
    editError.value = errorMessage(error)
  } finally {
    saving.value = false
  }
}

/** 关闭表单，旧的候选请求不会影响下一个草稿。 */
function cancelEdit() {
  editing.value = null
  searching.cancel()
  candidateBusy.value = false
}

/** 移除规则保留授权关系，删除后回到有效页。 */
async function remove() {
  const target = removal.value
  if (!target || !may('DELETE') || saving.value) return
  saving.value = true
  editError.value = ''
  try {
    await api(`/role-constraints/${target.id}`, 'DELETE')
    removal.value = null
    await load(Math.min(page.value, Math.floor(Math.max(0, total.value - 2) / rulePageSize)))
    notify('授权约束已移除。')
  } catch (error) {
    editError.value = errorMessage(error)
  } finally {
    saving.value = false
  }
}

onMounted(() => load())
onUnmounted(() => {
  reading.cancel()
  searching.cancel()
})
</script>

<template>
  <Modal title="授权约束" :busy="saving" wide @close="emit('close')">
    <p v-if="!canRead" class="muted">当前账号没有查看授权约束的权限。</p>
    <p v-else-if="loading" role="status">正在读取授权约束…</p>
    <p v-else-if="loadError" class="error" role="alert">
      {{ loadError }} <button class="secondary" @click="load(page)">重试</button>
    </p>
    <template v-else>
      <template v-if="editing === null && !removal">
        <p class="muted">规则校验直接配置与继承关系，停用后保留的配置也会参与。</p>
        <div class="table-scroll">
          <table aria-label="授权约束列表">
            <thead><tr><th>名称</th><th>关系</th><th>类型</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="rule in rows" :key="rule.id">
                <td>{{ rule.definition.name }}</td>
                <td>{{ relationLabel[rule.definition.relation] }}</td>
                <td>{{ types.find(option => option.code === rule.definition.type)?.name ?? rule.definition.type }}</td>
                <td class="row-actions">
                  <button v-if="may('PUT')" class="text-button" @click="edit(rule)">编辑</button>
                  <button v-if="may('DELETE')" class="text-button danger"
                    @click="removal = rule; editError = ''">移除</button>
                </td>
              </tr>
              <tr v-if="!rows.length"><td colspan="4">暂无授权约束</td></tr>
            </tbody>
          </table>
        </div>
        <Pagination :page="page" :size="rulePageSize" :total="total" :busy="loading" @change="load" />
        <footer class="dialog-actions">
          <button class="secondary" @click="emit('close')">关闭</button>
          <button v-if="may('POST')" class="primary" @click="edit('new')">新增约束</button>
        </footer>
      </template>

      <form v-else-if="editing !== null" class="constraint-form" @submit.prevent="save">
        <fieldset :disabled="saving || !writable">
          <label>规则名称<input v-model="form.name" required maxlength="100" /></label>
          <div class="constraint-row">
            <label>约束关系
              <select v-model="form.relation" @change="changeRelation">
                <option v-for="(label, relation) in relationLabel" :key="relation" :value="relation">
                  {{ label }}
                </option>
              </select>
            </label>
            <label>规则类型
              <select v-model="form.type" required @change="changeType">
                <option v-for="option in types" :key="option.code" :value="option.code">{{ option.name }}</option>
              </select>
            </label>
          </div>
          <div v-if="kind?.bounds" class="constraint-row">
            <label>最少成员<input v-model.number="form.minimum" type="number" min="0" max="64" /></label>
            <label>最多成员<input v-model.number="form.maximum" type="number" min="1" max="64" required /></label>
          </div>
          <p v-if="kind?.prerequisites" class="muted">
            选中任一规则成员时，必须同时选中全部必需成员。只选必需成员时，不要求同时选择规则成员。
          </p>
          <section aria-label="已选成员" class="constraint-selection">
            <strong>规则成员</strong>
            <span v-if="!form.memberIds.length">尚未选择</span>
            <button v-for="id in form.memberIds" :key="id" class="text-button" type="button"
              :aria-label="`移除成员 ${labels.get(id) ?? id}`" @click="choose(id, false)">
              {{ labels.get(id) ?? `#${id}` }} ×
            </button>
          </section>
          <section v-if="kind?.prerequisites" aria-label="已选必需成员" class="constraint-selection">
            <strong>必需成员</strong>
            <span v-if="!form.requiredIds?.length">尚未选择</span>
            <button v-for="id in form.requiredIds" :key="id" class="text-button" type="button"
              :aria-label="`移除必需成员 ${labels.get(id) ?? id}`" @click="choose(id, true)">
              {{ labels.get(id) ?? `#${id}` }} ×
            </button>
          </section>

          <div class="constraint-row">
            <label v-if="form.relation === 'ROLE_PERMISSION' && systems.length">应用
              <select v-model="systemId" @change="permissions = []; browse(0)">
                <option v-for="system in systems" :key="system.id" :value="system.id">{{ system.name }}</option>
              </select>
            </label>
            <label>搜索成员<input v-model="search" maxlength="100" @keydown.enter.prevent="browse(0)" /></label>
            <button type="button" class="secondary" :disabled="candidateBusy" @click="browse(0)">搜索</button>
          </div>
          <p v-if="candidateBusy" role="status">正在查询成员…</p>
          <p v-else-if="candidateError" class="error" role="alert">{{ candidateError }}</p>
          <ul v-else class="constraint-candidates" aria-label="候选成员">
            <li v-if="!visibleCandidates.length">暂无匹配成员</li>
            <li v-for="item in visibleCandidates" :key="item.id">
              <span>{{ item.name }} · {{ item.code }}</span>
              <button type="button" class="text-button" :aria-pressed="form.memberIds.includes(item.id)"
                @click="choose(item.id, false)">{{ form.memberIds.includes(item.id) ? '已选为成员' : '选为成员' }}</button>
              <button v-if="kind?.prerequisites" type="button" class="text-button"
                :aria-pressed="!!form.requiredIds?.includes(item.id)" @click="choose(item.id, true)">
                {{ form.requiredIds?.includes(item.id) ? '已选为必需' : '选为必需' }}
              </button>
            </li>
          </ul>
          <Pagination :page="candidatePage" :size="candidatePageSize"
            :total="form.relation === 'USER_ROLE' ? candidateTotal : filteredPermissions.length"
            :busy="candidateBusy" @change="browse" />
        </fieldset>
        <p v-if="editError" class="error" role="alert">{{ editError }}</p>
        <footer class="dialog-actions">
          <button type="button" class="secondary" :disabled="saving" @click="cancelEdit">取消</button>
          <button v-if="writable" class="primary" :disabled="saving || !kind">保存约束</button>
        </footer>
      </form>

      <section v-else-if="removal">
        <p>确认移除「{{ removal.definition.name }}」？已有的角色和权限分配会保留。</p>
        <p v-if="editError" class="error" role="alert">{{ editError }}</p>
        <footer class="dialog-actions">
          <button class="secondary" :disabled="saving" @click="removal = null">取消</button>
          <button v-if="may('DELETE')" class="danger" :disabled="saving" @click="remove">确认移除</button>
        </footer>
      </section>
    </template>
  </Modal>
</template>

<style scoped>
.constraint-form fieldset { min-width: 0; margin: 0; padding: 0; border: 0; }
.constraint-row, .constraint-selection, .constraint-candidates li {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem 1rem;
}
.constraint-row { align-items: end; margin-block: 0.75rem; }
.constraint-row label { flex: 1 1 9rem; }
.constraint-selection { padding-block: 0.35rem; }
.constraint-candidates { margin: 0.5rem 0; padding: 0; list-style: none; }
.constraint-candidates li { padding: 0.2rem 0; }
.constraint-candidates li span { flex: 1 1 10rem; overflow-wrap: anywhere; }
</style>
