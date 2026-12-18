<script setup lang="ts">
import { errorStatus, errorField } from '../lib/http-error.ts'
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { api, canRoute, notify, session, refreshSession } from '../api.ts'
import { applicationActivationError, applicationEnabled, errorText, resourcePageAvailable } from '../lib/presentation.ts'
import PageActions from '../components/PageActions.vue'
import AppIcon from '../components/AppIcon.vue'
import Modal from '../components/Modal.vue'
import PermissionTree from '../components/PermissionTree.vue'
import { permissionKind, permissionRows } from '../lib/permission-tree.ts'

import type { Role, Schema } from '../types/contracts'

type Snapshot = Schema<'OnboardingSnapshotVO'>
type Plan = Schema<'OnboardingPlanDTO'>
type Operation = Schema<'OnboardingOperation'>
type RegisteredApi = Schema<'OnboardingApi'>
type Permission = Schema<'OnboardingPermission'>

const route = useRoute(), router = useRouter()
// 路由参数保留原始十进制路径文本，由后端统一校验 ID。
const systemId = route.params.id as `${number}`
const systemPath = `/systems/${systemId}` as const
const prefix = `${systemPath}/onboarding` as const
const template = '/systems/{id}/onboarding'
let active = true
let existingPermissions = new WeakSet<Permission>()
const sections = [
  { id: 'apis', name: 'API 接口' },
  { id: 'permissions', name: '菜单与权限' },
  { id: 'roles', name: '角色授权' },
]
const section = ref('apis'), busy = ref(false), error = ref('')
const snapshot = ref<Snapshot | null>(null), draft = ref<Plan | null>(null)
const openApiDocument = ref(''), preview = ref<Operation[]>([]), importSelection = ref<string[]>([]), overwrite = ref(false)
const selectedPermission = ref(0), selectedRole = ref(''), report = ref<Schema<'OnboardingReportVO'> | null>(null)
const permissionSearch = ref(''), grantSearch = ref('')
const testAccount = ref(''), testPassword = ref(''), diagnosticPlan = ref('')
const denied = ref(false), stale = ref(false), initialDraft = ref<Plan | null>(null)
const roleForm = ref<{ code: string; name: string } | null>(null), roleError = ref(''), roleCreateDenied = ref(false)
const pendingRole = ref<Role | null>(null)
const roleSelect = ref<HTMLSelectElement | null>(null)
const retryRoleRead = ref<HTMLButtonElement | null>(null)
const methods: RegisteredApi['method'][] = ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'HEAD', 'OPTIONS']
const apiForm = ref<{ method: RegisteredApi['method']; path: string; operationId: string }>({ method: 'GET', path: '', operationId: '' })
/** 配置由 JSON 数据组成，深拷贝后可独立编辑并比较。 */
function copy<Value>(value: Value): Value {
  return JSON.parse(JSON.stringify(value)) as Value
}
const administrator = () => session.me?.user.managementLevel === 5
const canRead = computed(() => administrator() && canRoute('GET', template, true))
const may = (suffix: string) => canRead.value && canRoute('POST', template + suffix, true)
const mayEdit = computed(() => may('/complete') && !denied.value)
const editable = computed(() => mayEdit.value && !stale.value && !pendingRole.value)
const canWriteRoles = computed(() => editable.value && canRoute('PUT', '/roles/{id}/permissions', true))
const canCreateRole = computed(() => canWriteRoles.value && canRoute('POST', '/roles', true) && !busy.value)
const permission = computed(() => draft.value?.permissions[selectedPermission.value])
/** 允许切回已保存的登录资格，但不允许借切换建立新的上下级关系。 */
const loginOptions = computed(() => {
  const items = draft.value?.permissions ?? []
  const saved = snapshot.value?.plan
  const original = saved?.loginPermissionCode
  const savedParents = new Map(saved?.permissions.map(item => [item.code, item.parentCode]))
  const parents = new Set(items.map(item => item.parentCode))
  return items.filter(item => {
    if (!item.enabled || item.type === 'API' || item.apiKeys.length) return false
    if (!item.parentCode && !parents.has(item.code)) return true
    if (item.code !== original || (item.parentCode && item.parentCode !== savedParents.get(item.code))) return false
    return items.every(child => child.parentCode !== original || savedParents.get(child.code) === original)
  })
})
const grant = computed(() =>
  draft.value?.roleGrants.find((item) => item.roleId === Number(selectedRole.value)),
)
const apiKey = (item: Pick<RegisteredApi, 'method' | 'path'>) => item.method + ' ' + item.path
const baseline = computed(() => snapshot.value?.plan)
const rows = computed(() => {
  const permissions = draft.value?.permissions || []
  return permissionRows(permissions.map((item, index) => ({
    ...item,
    id: item.code,
    index,
    parentId: item.parentCode ?? null,
    login: item.code === draft.value?.loginPermissionCode,
  })))
})
const permissionNames = computed(() => new Map(
  [...(baseline.value?.permissions || []), ...(draft.value?.permissions || [])]
    .map(item => [item.code, item.name]),
))
const currentReport = computed(() => diagnosticPlan.value === JSON.stringify(draft.value) ? report.value : null)
const dirty = computed(() => draft.value && baseline.value && JSON.stringify(draft.value) !== JSON.stringify(initialDraft.value))
const needsLoginSetup = computed(() => !!draft.value && !baseline.value?.loginPermissionCode)
const canSave = computed(() => editable.value && !busy.value && (dirty.value || needsLoginSetup.value))
const enabled = computed(() => applicationEnabled(snapshot.value?.system))
const canChangeEnabled = computed(() =>
  canRead.value && !busy.value && !stale.value && !pendingRole.value &&
  canRoute(enabled.value ? 'DELETE' : 'PATCH', '/systems/{id}', true) &&
  (enabled.value || (!dirty.value && !needsLoginSetup.value)),
)
const changes = computed(() => {
  if (!draft.value || !snapshot.value) return []
  const result = []
  const old = new Map(snapshot.value.plan.roleGrants.map((item) => [item.roleId, item.permissionCodes]))
  for (const item of draft.value.roleGrants) {
    const before = old.get(item.roleId) || []
    const added = item.permissionCodes.filter((code) => !before.includes(code))
    const removed = before.filter((code) => !item.permissionCodes.includes(code))
    if (added.length || removed.length) {
      const name = snapshot.value.roles.find((role) => role.id === item.roleId)?.name || item.roleId
      result.push({ roleId: item.roleId, added, removed, name })
    }
  }
  return result
})

/** 新应用提供未授予的登录资格草稿，只有显式保存才提交。 */
function acceptSnapshot(result: Snapshot) {
  const permissionCode = permission.value?.code
  snapshot.value = result
  const plan = copy(result.plan)
  const savedPermissionCount = plan.permissions.length
  if (!plan.loginPermissionCode && !plan.permissions.some(item => item.code === 'LOGIN')) {
    plan.permissions.push({
      code: 'LOGIN', name: '登录应用', type: 'MENU', parentCode: null, enabled: true, apiKeys: [],
    })
  }
  draft.value = { ...plan, loginPermissionCode: plan.loginPermissionCode || 'LOGIN' }
  existingPermissions = new WeakSet(draft.value.permissions.slice(0, savedPermissionCount))
  initialDraft.value = copy(draft.value)
  const loginCode = draft.value.loginPermissionCode
  const previousIndex = draft.value.permissions.findIndex((item) => item.code === permissionCode)
  const loginIndex = draft.value.permissions.findIndex((item) => item.code === loginCode)
  selectedPermission.value = previousIndex >= 0 ? previousIndex : Math.max(0, loginIndex)
  if (!result.roles.some((role) => String(role.id) === selectedRole.value)) {
    selectedRole.value = String(result.roles[0]?.id || '')
  }
  report.value = null
  preview.value = []
  importSelection.value = []
  overwrite.value = false
  testAccount.value = ''
  testPassword.value = ''
  denied.value = false
  stale.value = false
  pendingRole.value = null
}

/** 草稿仅留在页面内存中，重新读取前确认是否丢弃本地修改。 */
async function load() {
  if (busy.value || !canRead.value) return
  if (dirty.value && !window.confirm('重新读取会丢弃未保存的更改，是否继续？')) return
  busy.value = true
  error.value = ''
  try {
    const result = await api(prefix)
    if (active) {
      acceptSnapshot(result)
      openApiDocument.value = ''
      apiForm.value = { method: 'GET', path: '', operationId: '' }
    }
  } catch (e) {
    if (active && errorField(e, 'code') === 'ONBOARDING_RBAC_RESERVED' && resourcePageAvailable(canRoute))
      await router.replace('/resources')
    if (active) error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

/** 导入先预览，保留现有操作例外与停用状态，同名覆盖必须单独选择。 */
async function parse() {
  if (!editable.value || !may('/import') || busy.value || !openApiDocument.value.trim()) return
  busy.value = true
  error.value = ''
  preview.value = []
  importSelection.value = []
  overwrite.value = false
  try {
    const result = await api(`${prefix}/import`, 'POST', { document: openApiDocument.value })
    if (!active) return
    preview.value = result.operations
    importSelection.value = preview.value.map((item) => item.operationId)
  } catch (e) {
    if (active) error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

/** 上传只是读文本，不抓取OpenAPI中的服务器地址或远程引用。 */
async function fileSelected(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0]
  if (!file || !editable.value || !may('/import') || busy.value) return
  if (file.size > 1048576) {
    error.value = '规范文件最大 1 MiB。'
    return
  }
  busy.value = true
  error.value = ''
  try {
    const content = await file.text()
    if (active) openApiDocument.value = content
  } catch (e) {
    if (active) error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

/** 应用到草稿仍不写服务器，也不隐式给角色授予接口权限。 */
function applyImport() {
  if (!editable.value || !may('/import') || busy.value || !draft.value) return
  for (const operation of preview.value.filter((item) => importSelection.value.includes(item.operationId))) {
    const index = draft.value.operations.findIndex((item) => item.operationId === operation.operationId)
    if (index >= 0 && !overwrite.value) continue
    if (index < 0) draft.value.operations.push(copy(operation))
    else draft.value.operations[index] = copy(operation)
    const key = apiKey(operation)
    if (!draft.value.apis.some((item) => apiKey(item) === key)) {
      draft.value.apis.push({ method: operation.method, path: operation.path, enabled: true })
    }
  }
  preview.value = []
  importSelection.value = []
  overwrite.value = false
}

/** 只有本次新草稿项可移除，已有正式目录用停用保留编号和引用。 */
function addPermission() {
  if (!editable.value || busy.value || !draft.value) return
  const used = new Set(draft.value.permissions.map((item) => item.code))
  let index = 1
  while (used.has('permission-' + index)) index++
  draft.value.permissions.push({ code: 'permission-' + index, name: '新增权限', type: 'BUTTON', parentCode: null, enabled: true, apiKeys: [] })
  selectedPermission.value = draft.value.permissions.length - 1
  permissionSearch.value = ''
}

/** 新权限更改编码时，草稿里的显式关联仍指向同一项。 */
function changePermissionCode(event: Event) {
  const selected = permission.value
  if (!editable.value || busy.value || !draft.value || !selected || existingPermissions.has(selected)) return
  const input = event.target as HTMLInputElement
  const code = input.value.trim()
  const previous = selected.code
  error.value = ''
  if (!/^[A-Za-z0-9][A-Za-z0-9_.-]{0,99}$/.test(code) ||
      draft.value.permissions.some((item) => item !== selected && item.code === code)) {
    input.value = previous
    error.value = '请输入有效且唯一的权限编码。'
    return
  }
  selected.code = code
  if (draft.value.loginPermissionCode === previous) draft.value.loginPermissionCode = code
  for (const item of draft.value.permissions) {
    if (item.parentCode === previous) item.parentCode = code
  }
  for (const item of draft.value.roleGrants) {
    item.permissionCodes = item.permissionCodes.map((value) => value === previous ? code : value)
  }
}

function removePermission() {
  const selected = permission.value
  if (!editable.value || busy.value || !draft.value || !selected || existingPermissions.has(selected)) return
  if (draft.value.loginPermissionCode === selected.code ||
      draft.value.permissions.some((item) => item.parentCode === selected.code)) {
    error.value = '请先调整登录资格或该权限的下级归属。'
    return
  }
  draft.value.permissions.splice(selectedPermission.value, 1)
  for (const item of draft.value.roleGrants) {
    item.permissionCodes = item.permissionCodes.filter((code) => code !== selected.code)
  }
  selectedPermission.value = 0
}

/** 每个复选框只改变当前权限，不按菜单层级自动选择其他按钮。 */
function toggle(list: string[], value: string, event: Event) {
  const selected = (event.target as HTMLInputElement).checked
  const index = list.indexOf(value)
  if (selected && index < 0) list.push(value)
  else if (!selected && index >= 0) list.splice(index, 1)
}

/** 更新当前选中权限的 API 映射。 */
function togglePermissionApi(item: RegisteredApi, event: Event) {
  if (permission.value) toggle(permission.value.apiKeys, apiKey(item), event)
}

/** 检查结果分别标明配置有效、协议成功/失败及待启用。 */
async function check() {
  if (!may('/check') || busy.value || !draft.value) return
  const account = testAccount.value.trim()
  const password = testPassword.value
  if (Boolean(account) !== Boolean(password)) {
    error.value = '诊断账号和密码请同时填写，也可以同时留空。'
    return
  }
  busy.value = true
  error.value = ''
  report.value = null
  testAccount.value = ''
  testPassword.value = ''
  try {
    const body: Schema<'OnboardingCheckDTO'> = { plan: planForRequest(draft.value) }
    if (account) {
      body.testAccount = account
      body.testPassword = password
    }
    diagnosticPlan.value = JSON.stringify(draft.value)
    const result = await api(`${prefix}/check`, 'POST', body)
    if (active) report.value = result
  } catch (e) {
    if (active) error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

function planForRequest(plan: Plan): Plan {
  return { ...copy(plan), entryUrl: plan.entryUrl?.trim() || null }
}

function openRoleForm() {
  if (!canCreateRole.value) return
  roleForm.value = { code: '', name: '' }
  roleError.value = ''
  roleCreateDenied.value = false
}

/** 角色定义立即创建，当前应用的选权仍由应用配置草稿提交。 */
async function createRole() {
  if (!canCreateRole.value || roleCreateDenied.value || !roleForm.value) return
  const code = roleForm.value.code.trim()
  const name = roleForm.value.name.trim()
  if (!code || !name) return
  busy.value = true
  roleError.value = ''
  let created
  try {
    created = await api('/roles', 'POST', { code, name })
  } catch (e) {
    if (active) {
      roleError.value = errorText(e)
      roleCreateDenied.value = errorStatus(e) === 403
    }
    return
  } finally {
    busy.value = false
  }
  if (!active) return
  pendingRole.value = created
  roleForm.value = null
  await refreshCreatedRole()
}

/** 指纹包含完整配置和角色目录，只允许接纳本次新增空角色造成的差异。 */
function comparableConfiguration(result: Snapshot, roleId?: number) {
  return JSON.stringify({
    system: result.system,
    roles: result.roles.filter(role => role.id !== roleId),
    plan: {
      ...result.plan,
      baseFingerprint: '',
      roleGrants: result.plan.roleGrants.filter(grant => grant.roleId !== roleId),
    },
  })
}

/** 读取失败可重试读取。并发修改发生时保留草稿，交由原有重新读取流程处理。 */
async function refreshCreatedRole() {
  const created = pendingRole.value
  const currentSnapshot = snapshot.value
  const initial = initialDraft.value
  const plan = draft.value
  if (!created || busy.value || !canRead.value || !currentSnapshot || !initial || !plan) return
  busy.value = true
  error.value = ''
  try {
    const fresh = await api(prefix)
    if (!active) return
    const role = fresh.roles.find(role => role.id === created.id)
    const createdGrant = fresh.plan.roleGrants.find(grant => grant.roleId === created.id)
    if (!role || (['code', 'name', 'type', 'enabled'] as const).some(field => role[field] !== created[field]) ||
        !createdGrant ||
        createdGrant.permissionCodes.length ||
        comparableConfiguration(fresh, created.id) !== comparableConfiguration(currentSnapshot)) {
      pendingRole.value = null
      stale.value = true
      error.value = '角色已创建。配置已变化，请重新读取应用配置。'
      return
    }
    for (const updated of [initial, plan]) {
      updated.baseFingerprint = fresh.plan.baseFingerprint
      updated.roleGrants.push(copy(createdGrant))
    }
    snapshot.value = fresh
    pendingRole.value = null
    selectedRole.value = String(created.id)
    report.value = null
    notify('角色已创建，可为其选择当前应用的权限。')
  } catch (e) {
    if (active) error.value = '角色已创建，读取角色失败。' + errorText(e)
  } finally {
    busy.value = false
  }
  if (active) {
    await nextTick()
    const target = pendingRole.value ? retryRoleRead : roleSelect
    target.value?.focus()
  }
}

/** 保存应用配置时保留启停状态。 */
async function save() {
  if (!canSave.value || !draft.value) return
  busy.value = true
  error.value = ''
  try {
    const result = await api(`${prefix}/complete`, 'POST', { plan: planForRequest(draft.value), activate: false })
    if (!active) return
    acceptSnapshot(result)
    notify('应用配置已保存。')
  } catch (e) {
    if (active) {
      error.value = errorText(e)
      if (errorStatus(e) === 403) denied.value = true
      if (errorStatus(e) === 409 && errorField(e, 'code') === 'ONBOARDING_STALE') stale.value = true
    }
    return
  } finally {
    busy.value = false
  }
  const token = session.token
  const savedPath = router.currentRoute.value.fullPath
  try {
    await refreshSession()
  } catch (e) {
    // 能力刷新失败可能卸载配置页，当前会话仍需收到保存结果。
    if (session.token === token && router.currentRoute.value.fullPath === savedPath) {
      const requestId = errorField(e, 'requestId')
      notify('配置已保存。身份权限刷新失败，请重新读取配置。' + (requestId ? ' · 请求号 ' + requestId : ''))
    }
  }
}

/** 使用应用列表的同一启停接口。停用时已有草稿可继续编辑。 */
async function changeEnabled() {
  if (!canChangeEnabled.value || !snapshot.value) return
  const stopping = enabled.value
  let statusSaved = false
  busy.value = true
  error.value = ''
  try {
    const system = stopping
      ? await api(systemPath, 'DELETE')
      : await api(systemPath, 'PATCH', { enabled: true })
    statusSaved = true
    if (!active) return
    snapshot.value.system = system
    stale.value = true
    notify(stopping ? '应用已停用。' : '应用已启用。')
    const fresh = await api(prefix)
    if (!active) return
    if (!dirty.value) {
      acceptSnapshot(fresh)
    } else if (draft.value && initialDraft.value &&
               comparableConfiguration(fresh) === comparableConfiguration(snapshot.value)) {
      initialDraft.value.baseFingerprint = fresh.plan.baseFingerprint
      draft.value.baseFingerprint = fresh.plan.baseFingerprint
      snapshot.value = fresh
      report.value = null
      stale.value = false
    } else {
      error.value = '应用已停用，服务器上的配置已变化。请核对草稿后重新读取配置。'
    }
  } catch (e) {
    if (active) error.value = stopping || statusSaved ? errorText(e) : applicationActivationError(e)
  } finally {
    busy.value = false
  }
}

/** 手工登记稳定路由，选择填写的操作标识用于外部实际鉴权。 */
function addApi() {
  if (!editable.value || busy.value || !draft.value) return
  error.value = ''
  const { method, path, operationId } = apiForm.value
  const routePath = path.trim()
  const id = operationId.trim()
  if (!methods.includes(method) || !routePath.startsWith('/') || /[\s?#]/.test(routePath) ||
      routePath.length > 512 || (id && !/^[A-Za-z0-9_.-]{1,128}$/.test(id))) {
    error.value = '请输入有效的路径模板及操作标识。'
    return
  }
  if (draft.value.apis.some(item => item.method === method && item.path === routePath) ||
      (id && draft.value.operations.some(item => item.operationId === id))) {
    error.value = 'API 方法与路径或操作标识已存在。'
    return
  }
  draft.value.apis.push({ method, path: routePath, enabled: true })
  if (id) {
    draft.value.operations.push({
      operationId: id, method, path: routePath, requiresPermission: true, permissionRoles: [],
    })
  }
  apiForm.value = { method: 'GET', path: '', operationId: '' }
}

function isNewApi(item: RegisteredApi) {
  return !baseline.value?.apis.some(saved => apiKey(saved) === apiKey(item))
}

function canRemoveDraftApi(item: RegisteredApi) {
  const plan = draft.value
  if (!plan) return false
  const key = apiKey(item)
  return isNewApi(item) &&
    !plan.operations.some((operation) => apiKey(operation) === key) &&
    !plan.permissions.some((permission) => permission.apiKeys.includes(key))
}

function removeDraftApi(item: RegisteredApi) {
  if (editable.value && !busy.value && draft.value && canRemoveDraftApi(item)) {
    draft.value.apis = draft.value.apis.filter((api) => api !== item)
  }
}

function leaving() {
  return !dirty.value || window.confirm('配置有未保存的更改，确定离开？')
}
function beforeUnload(event: BeforeUnloadEvent) {
  if (dirty.value) {
    event.preventDefault()
    event.returnValue = ''
  }
}
onBeforeRouteLeave(leaving)
onBeforeRouteUpdate((to, from) => to.params.id === from.params.id || leaving())
onMounted(() => {
  load()
  window.addEventListener('beforeunload', beforeUnload)
})
onUnmounted(() => {
  active = false
  testAccount.value = ''
  testPassword.value = ''
  window.removeEventListener('beforeunload', beforeUnload)
})
</script>
<template>
  <PageActions :busy="busy" @refresh="load">
    <button class="secondary" :disabled="busy" @click="router.push('/applications')">
      返回应用管理
    </button>
  </PageActions>
  <p v-if="error" class="error application-configuration-error" role="alert">{{ error }}</p>
  <section v-if="draft && snapshot && canRead" class="card panel application-configuration">
    <header class="configuration-header">
      <div>
        <div class="application-label">
          <span class="mono">{{ snapshot.system.code }}</span>
          <span class="badge" :class="{ green: enabled }">
            {{ enabled ? '已启用' : '已停用' }}
          </span>
        </div>
        <h2>{{ snapshot.system.name }}</h2>
      </div>
      <div class="configuration-actions">
        <button v-if="canRoute(enabled ? 'DELETE' : 'PATCH', '/systems/{id}', true)" class="secondary" :disabled="!canChangeEnabled" @click="changeEnabled">
          {{ enabled ? '停用应用' : '启用应用' }}
        </button>
        <button v-if="mayEdit" class="primary icon-label" :disabled="!canSave" @click="save">
          <AppIcon name="check" />保存配置
        </button>
      </div>
    </header>
    <p v-if="!enabled && (dirty || needsLoginSetup)" class="muted">先保存配置，再启用应用。</p>

    <nav class="configuration-tabs" aria-label="应用配置">
      <button
        v-for="item in sections" :key="item.id" type="button"
        class="secondary" :aria-pressed="section === item.id" :class="{ current: section === item.id }"
        @click="section = item.id"
      >{{ item.name }}</button>
    </nav>

    <section v-if="section === 'apis'" class="configuration-section" aria-labelledby="api-heading">
      <h3 id="api-heading">API 接口</h3>
      <form class="api-form" @submit.prevent="addApi">
        <label>HTTP 方法
          <select v-model="apiForm.method" :disabled="!editable || busy">
            <option v-for="method in methods" :key="method">{{ method }}</option>
          </select>
        </label>
        <label>路径模板
          <input v-model="apiForm.path" placeholder="/items/{id}" required
            maxlength="512" :disabled="!editable || busy" />
        </label>
        <label>操作标识（可选）
          <input v-model="apiForm.operationId" maxlength="128" :disabled="!editable || busy" />
        </label>
        <button v-if="mayEdit" type="submit" class="secondary" :disabled="!editable || busy">添加 API</button>
      </form>
      <p class="muted">变更路由时登记新接口并调整映射，再停用旧接口以保留其记录。</p>
      <details>
        <summary>从 OpenAPI 导入</summary>
        <p class="muted">选择预览中的接口并加入草稿，保存后生效。</p>
        <label>上传规范
          <input type="file" accept=".json,.yaml,.yml"
            :disabled="!editable || !may('/import') || busy" @change="fileSelected" />
        </label>
        <label>OpenAPI内容
          <textarea v-model="openApiDocument" rows="7" maxlength="1048576"
            placeholder="粘贴 JSON 或 YAML 规范" :disabled="!editable || !may('/import') || busy"
          />
        </label>
        <button v-if="mayEdit && may('/import')" class="secondary" :disabled="!editable || !openApiDocument.trim() || busy" @click="parse">
          预览导入
        </button>
        <div v-if="preview.length" class="import-preview">
          <h4>导入预览</h4>
          <label v-for="item in preview" :key="item.operationId" class="check">
            <input v-model="importSelection" type="checkbox" :value="item.operationId"
              :disabled="!editable || !may('/import') || busy" />
            {{ item.method }} {{ item.path }} · {{ item.operationId }}
          </label>
          <label class="check">
            <input v-model="overwrite" type="checkbox" :disabled="!editable || !may('/import') || busy" />
            用导入内容更新同名操作及条件门禁
          </label>
          <button v-if="mayEdit && may('/import')" class="primary" :disabled="!editable || !importSelection.length || busy"
            @click="applyImport">应用到草稿</button>
        </div>
      </details>

      <div class="table-scroll">
        <table aria-label="API 接口列表">
          <thead><tr><th scope="col">方法</th><th scope="col">路径模板</th>
            <th scope="col">状态</th><th scope="col">操作</th></tr></thead>
          <tbody>
            <tr v-for="item in draft.apis" :key="apiKey(item)">
              <td class="mono">{{ item.method }}</td>
              <td class="mono route-path">{{ item.path }}</td>
              <td>
                <label class="check">
                  <input v-model="item.enabled" type="checkbox" :disabled="!editable || busy"
                    :aria-label="'启用 ' + apiKey(item)" />
                  {{ item.enabled ? '已启用' : '已停用' }}
                </label>
              </td>
              <td>
                <button v-if="isNewApi(item) && mayEdit" class="text-button danger"
                  :disabled="!editable || busy || !canRemoveDraftApi(item)"
                  :title="!canRemoveDraftApi(item) ? '请先解除草稿中的映射及操作标识' : ''"
                  @click="removeDraftApi(item)">移除草稿 API</button>
              </td>
            </tr>
            <tr v-if="!draft.apis.length"><td colspan="4" class="empty">尚未登记 API</td></tr>
          </tbody>
        </table>
      </div>

      <details v-if="draft.operations.length">
        <summary>操作标识（{{ draft.operations.length }}项）</summary>
        <p class="muted">接入应用仍须校验业务对象权限。操作标识以方法和路径定位 API。</p>
        <div class="table-scroll">
          <table aria-label="操作标识列表">
            <thead><tr><th scope="col">标识</th><th scope="col">接口</th><th scope="col">权限判断</th>
              <th scope="col">条件角色</th><th scope="col">操作</th></tr></thead>
            <tbody>
              <tr v-for="(item, index) in draft.operations" :key="item.operationId">
                <td class="mono">{{ item.operationId }}</td>
                <td class="mono route-path">{{ apiKey(item) }}</td>
                <td>
                  <label class="check">
                    <input v-model="item.requiresPermission" type="checkbox" :disabled="!editable || busy" />
                    需要权限
                  </label>
                </td>
                <td>
                  <input :value="item.permissionRoles.join(',')" aria-label="条件角色编码"
                    :disabled="!editable || busy" placeholder="留空表示所有角色"
                    @change="item.permissionRoles = ($event.target as HTMLInputElement).value.split(',').map(value => value.trim()).filter(Boolean)"
                  />
                </td>
                <td>
                  <button v-if="mayEdit" class="text-button danger" :disabled="!editable || busy"
                    @click="draft.operations.splice(index, 1)">移除操作标识</button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </details>
    </section>

    <section v-else-if="section === 'permissions'" class="configuration-section" aria-labelledby="permission-heading">
      <div class="section-heading">
        <h3 id="permission-heading">菜单与权限</h3>
        <button v-if="mayEdit" class="secondary" :disabled="!editable || busy" @click="addPermission">新增权限</button>
      </div>
      <div class="permission-editor">
        <div>
          <label>搜索应用权限
            <input v-model="permissionSearch" maxlength="100" placeholder="名称或编码" />
          </label>
          <PermissionTree
            class="permission-list"
            :rows="rows"
            :query="permissionSearch"
            label="应用权限目录"
          >
            <template #default="{ node }">
              <button type="button" class="permission-choice"
                :class="{ selected: selectedPermission === node.index }"
                :aria-pressed="selectedPermission === node.index" @click="selectedPermission = node.index">
                {{ node.name }}<small>{{ permissionKind({ ...node, systemCode: snapshot?.system.code }) }} · {{ node.code }}</small>
              </button>
            </template>
          </PermissionTree>
        </div>
        <div v-if="permission" class="permission-form">
          <label>权限编码
            <input :value="permission.code" maxlength="100"
              :disabled="!editable || busy || existingPermissions.has(permission)" @change="changePermissionCode" />
          </label>
          <label>权限名称
            <input v-model="permission.name" maxlength="191" :disabled="!editable || busy" />
          </label>
          <div class="configuration-fields">
            <label>权限类型
              <select v-model="permission.type" :disabled="!editable || busy">
                <option>MENU</option><option>BUTTON</option><option>API</option>
              </select>
            </label>
            <label v-if="permission.code !== draft.loginPermissionCode">上级菜单
              <select v-model="permission.parentCode" :disabled="!editable || busy">
                <option v-if="permission.parentCode && permission.parentCode === draft.loginPermissionCode"
                  :value="permission.parentCode" disabled>无上级（保留旧关联）</option>
                <option :value="null">无上级</option>
                <option v-for="item in draft.permissions.filter(item => item.type === 'MENU' &&
                  item.code !== permission?.code && item.code !== draft?.loginPermissionCode)"
                  :key="item.code" :value="item.code">{{ item.name }} · {{ item.code }}</option>
              </select>
            </label>
          </div>
          <label class="check">
            <input v-model="permission.enabled" type="checkbox" :disabled="!editable || busy" />
            启用权限
          </label>
          <fieldset>
            <legend>关联API</legend>
            <label v-for="item in draft.apis" :key="apiKey(item)" class="check">
              <input :checked="permission.apiKeys.includes(apiKey(item))" type="checkbox" :disabled="!editable || busy"
                @change="togglePermissionApi(item, $event)" />
              {{ apiKey(item) }}
            </label>
            <p v-if="!draft.apis.length" class="muted">请先到「API 接口」登记接口。</p>
          </fieldset>
          <button v-if="!existingPermissions.has(permission) && mayEdit" class="text-button danger"
            :disabled="!editable || busy" @click="removePermission">移除草稿权限</button>
        </div>
      </div>
      <label>独立登录资格
        <select v-model="draft.loginPermissionCode" :disabled="!editable || busy" aria-describedby="application-login-help">
          <option v-for="item in loginOptions"
            :key="item.code" :value="item.code">{{ item.name }} · {{ item.code }}</option>
        </select>
      </label>
      <p id="application-login-help" class="muted">
        登录资格是一项独立的菜单或按钮权限。请在「角色授权」中将它授给角色。员工凭有效账号和该权限，可通过 RBAC 对已启用应用的准入校验。
      </p>
    </section>

    <section v-else-if="section === 'roles'" class="configuration-section" aria-labelledby="roles-heading">
      <div class="section-heading">
        <h3 id="roles-heading">角色授权</h3>
        <button v-if="mayEdit && canRoute('PUT', '/roles/{id}/permissions', true) && canRoute('POST', '/roles', true)" class="secondary" :disabled="!canCreateRole" @click="openRoleForm">新增角色</button>
      </div>
      <button v-if="pendingRole" ref="retryRoleRead" class="secondary"
        :disabled="busy || !canRead" @click="refreshCreatedRole">重新读取角色</button>
      <label>当前配置角色
        <select ref="roleSelect" v-model="selectedRole" :disabled="busy" aria-describedby="application-role-code-help">
          <option v-for="role in snapshot.roles" :key="role.id" :value="String(role.id)">
            {{ role.name }} · {{ role.code }}{{ role.enabled ? '' : '（已停用）' }}
          </option>
        </select>
      </label>
      <p id="application-role-code-help" class="muted">应用若要求指定角色编码，请核对编码。角色名称用于显示。</p>
      <fieldset v-if="grant">
        <legend>该角色在当前应用的权限</legend>
        <label>搜索角色授权
          <input v-model="grantSearch" maxlength="100" placeholder="名称或编码" />
        </label>
        <PermissionTree class="permission-list" :rows="rows" :query="grantSearch" label="角色授权权限树">
          <template #default="{ node }">
            <label class="check permission-grant">
              <input :checked="grant.permissionCodes.includes(node.code)" type="checkbox"
                :disabled="!canWriteRoles || busy || (!node.enabled && !grant.permissionCodes.includes(node.code))"
                @change="toggle(grant.permissionCodes, node.code, $event)" />
              <span>{{ node.name }}（{{ node.code }}）</span>
              <small aria-hidden="true">{{ permissionKind({ ...node, systemCode: snapshot?.system.code }) }}{{ node.enabled ? '' : ' · 停用' }}</small>
            </label>
          </template>
        </PermissionTree>
      </fieldset>
      <details v-if="changes.length" open>
        <summary>本次角色权限变更</summary>
        <div v-for="item in changes" :key="item.roleId" class="change-row">
          <strong>{{ item.name }}</strong>
          <p v-if="item.added.length">新增权限 {{ item.added.map(code => permissionNames.get(code) || code).join('、') }}</p>
          <p v-if="item.removed.length">撤回权限 {{ item.removed.map(code => permissionNames.get(code) || code).join('、') }}</p>
        </div>
      </details>
      <p v-if="!canRoute('PUT', '/roles/{id}/permissions', true)" class="muted">
        当前账号没有配置角色权限的 API 资格。
      </p>
      <p class="muted">在「人员管理」中向员工分配角色。应用自行维护本地人员档案、账号绑定和业务访问范围。</p>
    </section>

    <details class="configuration-section application-options">
      <summary>应用地址与诊断</summary>
      <label>应用地址（可选）
        <input v-model="draft.entryUrl" type="url" maxlength="512"
          :disabled="!editable || busy" placeholder="https://example.com" />
      </label>
      <p class="muted">
        配置地址后，允许该网址的精确 Origin 调用外部身份接口。
        当前登录资格为 <strong>{{ draft.loginPermissionCode }}</strong>。
      </p>
      <div v-if="may('/check')" class="application-diagnostics">
        <h4>可选接入诊断</h4>
        <p class="muted">可检查当前草稿是否满足启用条件。填写专用账号后，也可验证已保存配置的登录流程。</p>
        <div class="configuration-fields">
          <label>诊断账号
            <input v-model="testAccount" maxlength="100" autocomplete="off" :disabled="busy" />
          </label>
          <label>诊断密码
            <input v-model="testPassword" type="password" maxlength="100" autocomplete="new-password" :disabled="busy" />
          </label>
        </div>
        <button class="secondary" :disabled="busy" @click="check">开始诊断</button>
        <p v-if="report && !currentReport" class="muted">配置已修改，可重新诊断。</p>
        <div v-else-if="currentReport" class="check-results" role="status">
          <p>{{ currentReport.configurationValid ? '配置满足启用条件' : '配置待修正' }}</p>
          <ul v-if="currentReport.errors.length"><li v-for="item in currentReport.errors" :key="item">{{ item }}</li></ul>
          <p v-for="item in currentReport.protocolChecks" :key="item.code">
            {{ item.message }} <small v-if="item.httpStatus">HTTP {{ item.httpStatus }}</small>
          </p>
        </div>
      </div>
    </details>
  </section>
  <p v-else-if="busy" class="muted">正在读取应用配置…</p>
  <p v-else-if="!canRead" class="muted">当前账号没有读取应用配置的权限。</p>
  <Modal v-if="roleForm" title="新增角色" :busy="busy" @close="roleForm = null">
    <form @submit.prevent="createRole">
      <label>角色编码
        <input v-model="roleForm.code" required maxlength="100" :disabled="busy" />
      </label>
      <label>角色名称
        <input v-model="roleForm.name" required maxlength="100" :disabled="busy" />
      </label>
      <p class="muted">保存角色后，可以为它选择当前应用的权限。</p>
      <p v-if="roleError" class="error" role="alert">{{ roleError }}</p>
      <footer class="dialog-actions">
        <button type="button" class="secondary" :disabled="busy" @click="roleForm = null">取消</button>
        <button v-if="canWriteRoles && canRoute('POST', '/roles', true) && !roleCreateDenied" class="primary"
          :disabled="busy || !roleForm.code.trim() || !roleForm.name.trim()">
          保存角色
        </button>
      </footer>
    </form>
  </Modal>
</template>

<style scoped>
.application-configuration-error { white-space: pre-line; }
.application-configuration { padding: 24px 28px; }
.configuration-header, .section-heading { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.configuration-header h2 { margin: 10px 0 0; font-size: 22px; }
.configuration-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.application-label { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; color: #5b7090; }
.configuration-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  padding: 18px 0;
  margin-bottom: 22px;
  border-bottom: 1px solid #e6ecf5;
}
.configuration-tabs .current { color: #315ff2; border-color: #315ff2; }
.configuration-section { min-height: 300px; }
.configuration-section h3 { margin: 0 0 14px; font-size: 18px; }
.configuration-section h4 { margin: 0 0 12px; font-size: 15px; }
.section-heading h3 { margin-bottom: 0; }
.configuration-section label:not(.check) {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 12px 0;
  font-size: 13px;
  color: #5b7090;
}
.configuration-section textarea {
  width: 100%;
  resize: vertical;
  border: 1px solid #d9e2ef;
  border-radius: 6px;
  padding: 12px;
  font-family: Consolas, monospace;
  font-size: 13px;
}
.configuration-section select, .configuration-section input:not([type=checkbox]) { width: 100%; }
.api-form {
  display: grid;
  grid-template-columns: minmax(95px, .8fr) minmax(210px, 2fr) minmax(155px, 1.4fr) auto;
  gap: 14px;
  align-items: end;
}
.api-form button { margin: 0 0 12px; white-space: nowrap; }
.configuration-fields { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.configuration-section .check { display: flex; align-items: center; gap: 8px; margin: 9px 0; font-size: 13px; }
.configuration-section input[type=checkbox] { width: 15px; height: 15px; flex-shrink: 0; }
.configuration-section fieldset { padding: 14px 16px; border: 1px solid #e1e8f2; border-radius: 7px; margin: 16px 0; }
.configuration-section legend { font-size: 13px; color: #5b7090; padding: 0 6px; }
.configuration-section details { margin: 16px 0; font-size: 13px; }
.configuration-section summary { cursor: pointer; color: #4561a1; }
.application-options { min-height: 0; margin-top: 20px; padding-top: 16px; border-top: 1px solid #e6ecf5; }
.application-diagnostics { margin-top: 18px; }
.configuration-section table { margin-top: 12px; }
.route-path { overflow-wrap: anywhere; }
.import-preview, .check-results { margin: 16px 0; padding: 16px; background: #f4f7fc; border-radius: 8px; }
.check-results small { color: #6a7e9b; }
.permission-editor { display: grid; grid-template-columns: minmax(185px, 28%) 1fr; gap: 20px; margin: 16px 0; }
.permission-list { max-height: 470px; overflow-y: auto; border: 1px solid #e5ebf4; border-radius: 8px; }
.permission-choice { display: block; text-align: left; flex: 1; min-width: 0; overflow-wrap: anywhere; padding: 12px 14px; border: 0; border-bottom: 1px solid #edf1f6; background: white; color: #34506f; }
.permission-choice small { display: block; margin-top: 4px; font-size: 11px; color: #526a8c; }
.permission-choice.selected { background: #eef3ff; color: #315ff2; }
.permission-form label:first-child { margin-top: 0; }
.permission-grant { min-width: 0; overflow-wrap: anywhere; }
.permission-grant small { color: #526a8c; }
.change-row { border-bottom: 1px solid #e8eef6; padding: 12px 0; font-size: 13px; }
@media (max-width: 920px) {
  .api-form { grid-template-columns: 1fr 1fr; }
  .api-form button { justify-self: start; }
}
@media (max-width: 620px) {
  .application-configuration { padding: 18px; }
  .configuration-header { align-items: flex-start; flex-direction: column; gap: 12px; }
  .permission-editor, .configuration-fields, .api-form { grid-template-columns: 1fr; gap: 10px; }
}
</style>
