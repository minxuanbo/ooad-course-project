<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { api, canRoute, notify, session } from '../api.ts'
import { queryPath } from '../lib/http-query.ts'
import { directorySystemCode, permissionDirectory } from '../lib/permission-tree.ts'
import { RequestGeneration } from '../lib/presentation.ts'
import { errorMessage, isConflict } from '../lib/http-error.ts'
import type { HttpMethod, Schema, System } from '../types/contracts'
import Modal from '../components/Modal.vue'
import Pagination from '../components/Pagination.vue'
import PageActions from '../components/PageActions.vue'
import AppIcon from '../components/AppIcon.vue'
import ActionError from '../components/ActionError.vue'
import ConstraintScope from '../components/ConstraintScope.vue'

type Rule = Schema<'RoleConstraintVO'>
type Definition = Schema<'RoleConstraintDTO'>
type Draft = Definition & Required<Pick<Definition, 'scope' | 'scopeIds'>>
type RuleType = Schema<'RoleConstraintTypeVO'>
type Candidate = { id: number; code: string; name: string }
const filters = ref({ keyword: '', type: '', relation: '' as Definition['relation'] | '' })
const relations = [
  { label: '全部约束', value: '' },
  { label: '员工与角色', value: 'USER_ROLE' },
  { label: '角色与权限', value: 'ROLE_PERMISSION' },
] as const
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
const editError = ref<unknown>('')
const editing = ref<Rule | 'new' | null>(null)
const removal = ref<Rule | null>(null)
const form = ref<Draft>(empty())
const canRead = computed(() => may('GET'))
const kind = computed(() => types.value.find(option => option.code === form.value.type))
const relationLabel = { USER_ROLE: '员工与角色', ROLE_PERMISSION: '角色与权限' }
const canChange = computed(() => may('PUT') || may('DELETE'))
const subjectName = computed(() => form.value.relation === 'USER_ROLE' ? '员工' : '角色')
const employeeNames = ref<Record<number, string>>({})
const departmentNames = ref<Record<number, string>>({})
watch(() => session.me, () => {
  employeeNames.value = {}
  departmentNames.value = {}
})

/** 人员和部门名称只在当前页面会话复用，目录读取权撤销后退回编号。 */
function rememberScope(departments: boolean, id: number, label: string) {
  const directory = departments ? departmentNames : employeeNames
  directory.value[id] = label
}

function directoryNames(definition: Definition) {
  if (definition.scope === 'DEPARTMENT') {
    return canRoute('GET', '/departments/tree') ? departmentNames.value : undefined
  }
  return canRoute('GET', '/users') ? employeeNames.value : undefined
}

const scopeLabels = computed(() => {
  if (form.value.relation === 'USER_ROLE') return directoryNames(form.value)
  const rule = editing.value
  if (!rule || rule === 'new' || rule.definition.relation !== form.value.relation ||
      rule.definition.scope !== form.value.scope) return
  return rule.scopeLabels
})

/** 将范围与规则成员分开显示，同编号的员工、角色、权限互不影响。 */
function rangeTitle(definition: Definition) {
  const subject = definition.relation === 'USER_ROLE' ? '员工' : '角色'
  switch (definition.scope) {
    case 'DEPARTMENT': return '指定部门及下级'
    case 'INCLUDE': return '仅指定' + subject
    case 'EXCLUDE': return '排除指定' + subject
    default: return '全部' + subject
  }
}

function rangeNames(rule: Rule) {
  const { relation, scope, scopeIds } = rule.definition
  const subject = scope === 'DEPARTMENT' ? '部门' : relation === 'USER_ROLE' ? '员工' : '角色'
  const names = relation === 'ROLE_PERMISSION' ? rule.scopeLabels : directoryNames(rule.definition)
  return scopeIds?.map(id => {
    const label = names?.[id]
    if (label && relation === 'ROLE_PERMISSION') return label + ' #' + id
    return label || subject + ' #' + id
  }).join('、')
}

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
function empty(): Draft {
  return { name: '', relation: 'USER_ROLE', type: '', scope: 'ALL', scopeIds: [], memberIds: [], requiredIds: [] }
}

/** 按规则编号分页，忽略新请求发出后或组件卸载后才返回的旧结果。 */
async function load(next = 0) {
  if (!canRead.value) return
  const request = reading.next()
  loading.value = true
  loadError.value = ''
  try {
    const { relation, keyword, type } = filters.value
    const result = await api(queryPath(endpoint, {
      page: next, size: rulePageSize,
      relation: relation || undefined, keyword: keyword.trim() || undefined, type: type || undefined,
    }))
    if (!reading.current(request)) return
    if (next > 0 && result.total <= next * rulePageSize) {
      await load(Math.max(0, Math.ceil(result.total / rulePageSize) - 1))
      return
    }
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

function resetFilters() {
  filters.value = { keyword: '', type: '', relation: '' }
  return load()
}

/** 切换约束对象立即重查第一页，保留名称和类型条件。 */
function selectRelation(value: Definition['relation'] | '') {
  filters.value.relation = value
  void load()
}

/** 每次打开编辑器都复制已保存关系，读列表不会改写草稿。 */
function edit(rule: Rule | 'new') {
  if (saving.value || !may(rule === 'new' ? 'POST' : 'PUT')) return
  editing.value = rule
  removal.value = null
  editError.value = ''
  labels.value = new Map(Object.entries(rule === 'new' ? {} : rule.memberLabels ?? {})
    .map(([id, label]) => [Number(id), String(label)]))
  form.value = rule === 'new'
    ? { ...empty(), relation: filters.value.relation || 'USER_ROLE', type: filters.value.type || types.value[0]?.code || '' }
    : { ...rule.definition, scope: rule.definition.scope ?? 'ALL', scopeIds: [...(rule.definition.scopeIds ?? [])],
        memberIds: [...rule.definition.memberIds],
        requiredIds: [...(rule.definition.requiredIds ?? [])] }
  resetCandidates()
}

/** 只有关系方向变化才清空不再适用的成员编号。 */
function changeRelation() {
  form.value.scope = 'ALL'
  form.value.scopeIds = []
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
      if (!canRoute('GET', '/roles')) throw Error('当前账号没有读取角色列表的权限。')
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
  const application = form.value.relation === 'ROLE_PERMISSION'
    ? systems.value.find(item => item.id === systemId.value)
    : undefined
  for (const item of items) {
    const name = application ? application.name + ' / ' + item.name : item.name
    labels.value.set(item.id, name + ' · ' + item.code)
  }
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

// 仅当草稿确实变化时清除旧冲突。新授权最终仍由后端在事务内验证。
watch(form, () => { editError.value = '' }, { deep: true })

/** 预览只负责解释规则，允许服务端扩展新的约束类型。 */
const preview = computed(() => {
  const { scope, memberIds, requiredIds, minimum, maximum, type } = form.value
  if (!memberIds.length) return '请从候选列表中选择规则成员。'
  const who = (scope === 'ALL' ? '同一' : '适用范围内的每个') + subjectName.value
  const names = (ids: number[]) => ids.map(id => '「' + (labels.value.get(id)?.split(' · ')[0] ?? id) + '」').join('、')
  const chosen = names(memberIds)
  if (kind.value?.prerequisites) {
    return requiredIds?.length
      ? who + '拥有' + chosen + '中的任意一项时，必须同时拥有' + names(requiredIds) + '。'
      : '请选择必须同时拥有的成员。'
  }
  if (kind.value?.bounds) {
    if (!maximum) return '请填写最多可选的数量。'
    const min = minimum ? '至少选 ' + minimum + ' 项，' : ''
    return who + '可以不选。选择' + chosen + '时，' + min + '最多选 ' + maximum + ' 项。'
  }
  if (type === 'MUTEX') return who + '在' + chosen + '中最多只能拥有一项。'
  return kind.value?.name + '：' + chosen
})

/** 保存完整定义，失败保留用户的选择和输入。 */
async function save() {
  const target = editing.value
  if (target === null || !writable.value || !kind.value || saving.value) return
  const { scope, scopeIds } = form.value
  if (scope !== 'ALL' && !scopeIds.length) {
    const subject = scope === 'DEPARTMENT' ? '部门' : subjectName.value
    editError.value = (scope === 'EXCLUDE' ? '请选择要排除的' : '请选择适用的') + subject + '。'
    return
  }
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
    if (target === 'new') await resetFilters()
    else await load(page.value)
    notify('授权约束已保存。')
  } catch (error) {
    editError.value = error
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
    notify('授权约束已删除。')
  } catch (error) {
    editError.value = error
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
  <PageActions :busy="loading || saving" @refresh="load(page)">
    <button v-if="may('POST')" class="primary icon-label" :disabled="loading || !types.length" @click="edit('new')">
      <AppIcon name="plus" />新增约束
    </button>
  </PageActions>
  <section v-if="canRead" class="card panel rules" aria-label="授权规则">
    <div class="relation-tabs" role="group" aria-label="约束对象">
      <button v-for="item in relations" :key="item.value" type="button"
        :aria-pressed="item.value === filters.relation" @click="selectRelation(item.value)">
        {{ item.label }}
      </button>
    </div>
    <form class="toolbar" @submit.prevent="load()">
      <label>约束名称<input v-model="filters.keyword" maxlength="100" placeholder="搜索约束名称" /></label>
      <label>约束类型
        <select v-model="filters.type">
          <option value="">全部类型</option>
          <option v-for="option in types" :key="option.code" :value="option.code">{{ option.name }}</option>
        </select>
      </label>
      <button class="primary" :disabled="loading">查询</button>
      <button class="secondary" type="button" :disabled="loading" @click="resetFilters">重置</button>
    </form>
    <p v-if="loading" role="status">正在读取授权约束…</p>
    <p v-else-if="loadError" class="error" role="alert">
      {{ loadError }} <button class="secondary" @click="load(page)">重试</button>
    </p>
    <template v-else>
      <div class="table-scroll">
        <table aria-label="授权约束列表">
          <thead>
            <tr>
              <th>约束名称</th><th>约束对象</th><th>类型</th><th>适用范围</th><th>规则内容</th>
              <th v-if="canChange">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="rule in rows" :key="rule.id">
              <th scope="row">{{ rule.definition.name }}</th>
              <td>{{ relationLabel[rule.definition.relation] }}</td>
              <td>
                <span class="badge" :class="rule.definition.type">
                  {{ types.find(option => option.code === rule.definition.type)?.name ?? rule.definition.type }}
                </span>
              </td>
              <td class="scope-summary">
                <details v-if="(rule.definition.scopeIds?.length ?? 0) > 2">
                  <summary>{{ rangeTitle(rule.definition) }}（{{ rule.definition.scopeIds?.length }}）</summary>
                  {{ rangeNames(rule) }}
                </details>
                <template v-else>
                  {{ rangeTitle(rule.definition) }}
                  <small v-if="rule.definition.scopeIds?.length">{{ rangeNames(rule) }}</small>
                </template>
              </td>
              <td class="description">{{ rule.description }}</td>
              <td v-if="canChange" class="rule-actions">
                <button v-if="may('PUT')" class="text-button" @click="edit(rule)">编辑</button>
                <button v-if="may('DELETE')" class="text-button danger"
                  @click="removal = rule; editError = ''">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-if="!rows.length" class="empty">
        {{ filters.keyword || filters.type || filters.relation ? '暂无匹配的约束，请调整筛选条件。' : '还没有授权约束。' }}
      </p>
      <Pagination :page="page" :size="rulePageSize" :total="total" :busy="loading" @change="load" />
    </template>
  </section>
  <Modal v-if="editing !== null" :title="editing === 'new' ? '新增约束' : '编辑约束'" wide :busy="saving" @close="cancelEdit">
    <form id="rule-form" class="constraint-form" @submit.prevent="save">
      <ActionError :error="editError" title="约束未保存" />
      <fieldset :disabled="saving || !writable">
        <div class="constraint-heading">
          <label>规则名称<input v-model="form.name" required maxlength="100" /></label>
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
        <div class="constraint-body" :class="{ 'all-subjects': form.scope === 'ALL' }">
          <ConstraintScope :key="form.relation" v-model:scope="form.scope" v-model:ids="form.scopeIds"
            :relation="form.relation" :labels="scopeLabels" @resolved="rememberScope" />
          <section class="member-editor" aria-label="规则内容">
            <strong>{{ form.relation === 'USER_ROLE' ? '约束哪些角色' : '约束哪些权限' }}</strong>
            <div v-if="kind?.bounds" class="constraint-row">
              <label>最少成员<input v-model.number="form.minimum" type="number" min="0" max="64" /></label>
              <label>最多成员<input v-model.number="form.maximum" type="number" min="1" max="64" required /></label>
            </div>
            <p v-if="kind?.prerequisites" class="muted">
              选中任一规则成员时，必须同时选中全部必需成员。只选必需成员时，不要求同时选择规则成员。
            </p>
            <div class="rule-preview" role="status"><strong>规则预览</strong>{{ preview }}</div>
            <section aria-label="已选成员" class="constraint-selection">
              <strong>规则成员</strong>
              <span v-if="!form.memberIds.length">尚未选择</span>
              <button v-for="id in form.memberIds" :key="id" class="text-button" type="button"
                :class="{ 'conflict-item': isConflict(editError, form.relation, id) }"
                :aria-label="`移除成员 ${labels.get(id) ?? id}`" @click="choose(id, false)">
                {{ labels.get(id) ?? `#${id}` }} ×
              </button>
            </section>
            <section v-if="kind?.prerequisites" aria-label="已选必需成员" class="constraint-selection">
              <strong>必需成员</strong>
              <span v-if="!form.requiredIds?.length">尚未选择</span>
              <button v-for="id in form.requiredIds" :key="id" class="text-button" type="button"
                :class="{ 'conflict-item': isConflict(editError, form.relation, id) }"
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
              <li v-for="item in visibleCandidates" :key="item.id"
                :class="{ 'conflict-item': isConflict(editError, form.relation, item.id) }">
                <span>{{ item.name }} · {{ item.code }}</span>
                <button type="button" class="text-button" :aria-pressed="form.memberIds.includes(item.id)"
                  @click="choose(item.id, false)">{{ form.memberIds.includes(item.id) ? '已选为成员' : '选为成员' }}</button>
                <button v-if="kind?.prerequisites" type="button" class="text-button"
                  :aria-pressed="!!form.requiredIds?.includes(item.id)" @click="choose(item.id, true)">
                  {{ form.requiredIds?.includes(item.id) ? '已选为必需' : '选为必需' }}
                </button>
              </li>
            </ul>
            <Pagination v-if="(form.relation === 'USER_ROLE' ? candidateTotal : filteredPermissions.length) > candidatePageSize"
              :page="candidatePage" :size="candidatePageSize"
              :total="form.relation === 'USER_ROLE' ? candidateTotal : filteredPermissions.length"
              :busy="candidateBusy" @change="browse" />
          </section>
        </div>
      </fieldset>
    </form>
    <template #actions>
      <footer class="dialog-actions">
        <button type="button" class="secondary" :disabled="saving" @click="cancelEdit">取消</button>
        <button v-if="writable" form="rule-form" class="primary" :disabled="saving || !kind">保存约束</button>
      </footer>
    </template>
  </Modal>
  <Modal v-if="removal" title="删除约束" :busy="saving" @close="removal = null">
    <p>确认删除「{{ removal.definition.name }}」？已有的角色和权限分配会保留。</p>
    <ActionError :error="editError" title="约束未删除" />
    <footer class="dialog-actions">
      <button class="secondary" :disabled="saving" @click="removal = null">取消</button>
      <button v-if="may('DELETE')" class="danger" :disabled="saving" @click="remove">确认删除</button>
    </footer>
  </Modal>
</template>

<style scoped>
.relation-tabs {
  display: flex;
  gap: 24px;
  border-bottom: 1px solid #e6ecf5;
  margin-bottom: 16px;
}
.relation-tabs button {
  background: none;
  border: 0;
  border-radius: 0;
  border-bottom: 3px solid transparent;
  padding: 6px 2px 13px;
  font-size: 14px;
  color: #566986;
}
.relation-tabs [aria-pressed=true] { border-bottom-color: #315bd4; color: #224ac4; font-weight: 600; }
.rules .toolbar label { margin: 0; }
.rules .toolbar select { min-width: 132px; }
.rules tbody th {
  background: white;
  color: #263955;
  font-size: 14px;
  font-weight: 600;
  white-space: normal;
  overflow-wrap: anywhere;
  max-width: 200px;
}
.rules td { vertical-align: middle; white-space: nowrap; }
.rules .description, .rules .scope-summary { line-height: 1.6; white-space: normal; overflow-wrap: anywhere; }
.rules .description { width: 32%; }
.rules .scope-summary { min-width: 116px; max-width: 210px; }
.scope-summary summary { cursor: pointer; color: #2859d9; }
.scope-summary small { font-size: 12px; color: #53617a; }
.rule-actions button + button { margin-left: 12px; }
.badge.MUTEX { background: #fff0ef; color: #ad342d; }
.badge.COREQUISITE { background: #f3eeff; color: #6740ac; }
.badge.CARDINALITY { background: #edf3ff; color: #2859d9; }
.rule-preview {
  margin: 14px 0;
  background: #eff5ff;
  padding: 12px 16px;
  color: #314f8a;
  border-radius: 8px;
  font-size: 14px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.rule-preview strong { margin-right: 14px; }
.constraint-selection .text-button { border-radius: 5px; background: #f1f5fe; padding: 4px 8px; overflow-wrap: anywhere; }
.constraint-candidates li { border-bottom: 1px solid #edf0f5; }
.constraint-candidates [aria-pressed=true] { font-weight: bold; }
.constraint-heading, .constraint-body { display: grid; gap: 16px; }
.constraint-heading { grid-template-columns: 2fr 1fr 1fr; margin-bottom: 18px; }
.constraint-body { grid-template-columns: 2fr 3fr; border-top: 1px solid #e6ecf5; padding-top: 16px; }
.constraint-heading label, .member-editor { min-width: 0; }
.constraint-heading select, .constraint-heading input { height: 44px; }
.member-editor { padding-left: 16px; border-left: 1px solid #e6ecf5; }
.member-editor :deep(.pagination) { padding: 12px 0 0; }
@media (min-width: 761px) {
  .all-subjects { grid-template-columns: minmax(0, 1fr); }
  .all-subjects .scope-picker { display: grid; grid-template-columns: 2fr 3fr; gap: 16px; align-items: end; }
  .all-subjects .member-editor { padding-left: 0; border-left: 0; }
}
@media (max-width: 760px) {
  .constraint-heading { grid-template-columns: 1fr 1fr; gap: 10px; }
  .constraint-heading label:first-child { grid-column: 1 / -1; }
  .constraint-body { grid-template-columns: 1fr; }
  .member-editor { padding: 14px 0 0; border-left: 0; border-top: 1px solid #e6ecf5; }
  .rules .scope-summary { width: 100%; max-width: none; }
  .relation-tabs { gap: 0; justify-content: space-between; }
  .relation-tabs button { font-size: 13px; padding-inline: 0; }
  .rules table, .rules tbody { display: block; min-width: 0; }
  .rules thead { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
  .rules tr { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; border-bottom: 1px solid #edf0f5; padding-block: 14px; }
  .rules td, .rules tbody th { border: 0; padding: 0; }
  .rules tbody th, .rules .description { width: 100%; max-width: none; }
  .rules tbody td:nth-child(2) { font-size: 13px; color: #5b7090; }
}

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
