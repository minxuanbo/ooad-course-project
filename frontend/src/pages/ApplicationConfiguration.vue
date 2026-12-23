<script setup lang="ts">
import ActionError from '../components/ActionError.vue'
import { errorStatus, errorField } from '../lib/http-error.ts'
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { api, canRoute, notify, session, refreshSession } from '../api.ts'
import { errorText, resourcePageAvailable } from '../lib/presentation.ts'
import PageActions from '../components/PageActions.vue'
import AppIcon from '../components/AppIcon.vue'
import Modal from '../components/Modal.vue'
import PermissionTree from '../components/PermissionTree.vue'
import { permissionKind, permissionRows } from '../lib/permission-tree.ts'

import type { Role, Schema } from '../types/contracts'

type Snapshot = Schema<'ApplicationConfigurationSnapshotVO'>
type Plan = Schema<'ApplicationConfigurationPlanDTO'>
type RegisteredApi = Schema<'ApplicationConfigurationApi'>
type Permission = Schema<'ApplicationConfigurationPermission'>

const route = useRoute(), router = useRouter()
// 路由参数保留原始十进制路径文本，由后端统一校验 ID。
const systemId = route.params.id as `${number}`
const systemPath = `/systems/${systemId}` as const
const prefix = `${systemPath}/configuration` as const
const template = '/systems/{id}/configuration'
let active = true
let existingPermissions = new WeakSet<Permission>()
const sections = [
  { id: 'apis', name: 'API 接口' },
  { id: 'permissions', name: '菜单与权限' },
  { id: 'roles', name: '角色授权' },
]
const section = ref('apis'), busy = ref(false), error = ref<unknown>('')
const snapshot = ref<Snapshot | null>(null), draft = ref<Plan | null>(null)
const openApiDocument = ref(''), preview = ref<RegisteredApi[]>([]), importSelection = ref<string[]>([])
const selectedPermission = ref(0), selectedRole = ref('')
const permissionSearch = ref(''), grantSearch = ref('')
const denied = ref(false), stale = ref(false), initialDraft = ref<Plan | null>(null)
const roleForm = ref<{ code: string; name: string } | null>(null), roleError = ref<unknown>(''), roleCreateDenied = ref(false)
const pendingRole = ref<Role | null>(null)
const roleSelect = ref<HTMLSelectElement | null>(null)
const retryRoleRead = ref<HTMLButtonElement | null>(null)
const methods: RegisteredApi['method'][] = ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'HEAD', 'OPTIONS']
const apiForm = ref<{ method: RegisteredApi['method']; path: string }>({ method: 'GET', path: '' })
/** 配置由 JSON 数据组成，深拷贝后可独立编辑并比较。 */
function copy<Value>(value: Value): Value {
  return JSON.parse(JSON.stringify(value)) as Value
}
const administrator = () => session.me?.user.managementLevel === 5
const canRead = computed(() => administrator() && canRoute('GET', template, true))
const may = (suffix: string) => canRead.value && canRoute('POST', template + suffix, true)
const mayEdit = computed(() => may('/save') && !!snapshot.value?.plan.loginPermissionCode && !denied.value)
const editable = computed(() => mayEdit.value && !stale.value && !pendingRole.value)
const canWriteRoles = computed(() => editable.value && canRoute('PUT', '/roles/{id}/permissions', true))
const canCreateRole = computed(() => canWriteRoles.value && canRoute('POST', '/roles', true) && !busy.value)
const permission = computed(() => draft.value?.permissions[selectedPermission.value])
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
const dirty = computed(() => draft.value && baseline.value && JSON.stringify(draft.value) !== JSON.stringify(initialDraft.value))
const canSave = computed(() => editable.value && !busy.value && dirty.value)
const enabled = computed(() => snapshot.value?.system.enabled)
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

/** 登录资格来自后端固定登记，配置页只负责展示和授权。 */
function acceptSnapshot(result: Snapshot) {
  const permissionCode = permission.value?.code
  snapshot.value = result
  const plan = copy(result.plan)
  draft.value = { ...plan, loginPermissionCode: plan.loginPermissionCode ?? '' }
  existingPermissions = new WeakSet(draft.value.permissions)
  initialDraft.value = copy(draft.value)
  const loginCode = draft.value.loginPermissionCode
  const previousIndex = draft.value.permissions.findIndex((item) => item.code === permissionCode)
  const loginIndex = draft.value.permissions.findIndex((item) => item.code === loginCode)
  selectedPermission.value = previousIndex >= 0 ? previousIndex : Math.max(0, loginIndex)
  if (!result.roles.some((role) => String(role.id) === selectedRole.value)) {
    selectedRole.value = String(result.roles[0]?.id || '')
  }
  preview.value = []
  importSelection.value = []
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
      apiForm.value = { method: 'GET', path: '' }
    }
  } catch (e) {
    if (active && errorField(e, 'code') === 'APPLICATION_CONFIGURATION_RBAC_RESERVED' && resourcePageAvailable(canRoute))
      await router.replace('/resources')
    if (active) error.value = e
  } finally {
    busy.value = false
  }
}

/** 导入先预览，同一路由再次导入时保留原启停状态。 */
async function parse() {
  if (!editable.value || !may('/import') || busy.value || !openApiDocument.value.trim()) return
  busy.value = true
  error.value = ''
  preview.value = []
  importSelection.value = []
  try {
    const result = await api(`${prefix}/import`, 'POST', { document: openApiDocument.value })
    if (!active) return
    preview.value = result.apis
    importSelection.value = preview.value.map((item) => apiKey(item))
  } catch (e) {
    if (active) error.value = e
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
    if (active) error.value = e
  } finally {
    busy.value = false
  }
}

/** 应用到草稿仍不写服务器，也不隐式给角色授予接口权限。 */
function applyImport() {
  if (!editable.value || !may('/import') || busy.value || !draft.value) return
  for (const route of preview.value) {
    const key = apiKey(route)
    if (importSelection.value.includes(key) && !draft.value.apis.some(item => apiKey(item) === key)) {
      draft.value.apis.push(copy(route))
    }
  }
  preview.value = []
  importSelection.value = []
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
  if (draft.value.permissions.some(item => item.parentCode === selected.code)) {
    error.value = '请先调整该权限的下级归属。'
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
  if (errorField(error.value, 'code') === 'RBAC_CONSTRAINT_VIOLATION') error.value = ''
  const selected = (event.target as HTMLInputElement).checked
  const index = list.indexOf(value)
  if (selected && index < 0) list.push(value)
  else if (!selected && index >= 0) list.splice(index, 1)
}

/** 更新当前选中权限的 API 映射。 */
function togglePermissionApi(item: RegisteredApi, event: Event) {
  if (permission.value) toggle(permission.value.apiKeys, apiKey(item), event)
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
      roleError.value = e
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
    const result = await api(`${prefix}/save`, 'POST', { plan: copy(draft.value) })
    if (!active) return
    acceptSnapshot(result)
    notify('应用配置已保存。')
  } catch (e) {
    if (active) {
      error.value = e
      if (errorStatus(e) === 403) denied.value = true
      if (errorStatus(e) === 409 && errorField(e, 'code') === 'APPLICATION_CONFIGURATION_STALE') stale.value = true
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
      notify('配置已保存。身份权限刷新失败，请重新读取配置。')
    }
  }
}

/** 同一应用按 HTTP 方法与路径模板唯一登记接口。 */
function addApi() {
  if (!editable.value || busy.value || !draft.value) return
  error.value = ''
  const { method, path } = apiForm.value
  const routePath = path.trim()
  if (!methods.includes(method) || !routePath.startsWith('/') || /[\s?#]/.test(routePath) ||
      routePath.length > 512) {
    error.value = '请输入有效的路径模板。'
    return
  }
  if (draft.value.apis.some(item => item.method === method && item.path === routePath)) {
    error.value = 'API 方法与路径已存在。'
    return
  }
  draft.value.apis.push({ method, path: routePath, enabled: true })
  apiForm.value = { method: 'GET', path: '' }
}

function isNewApi(item: RegisteredApi) {
  return !baseline.value?.apis.some(saved => apiKey(saved) === apiKey(item))
}

function canRemoveDraftApi(item: RegisteredApi) {
  const plan = draft.value
  if (!plan) return false
  const key = apiKey(item)
  return isNewApi(item) &&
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
  window.removeEventListener('beforeunload', beforeUnload)
})
</script>
<template>
  <PageActions :busy="busy" @refresh="load">
    <button class="secondary" :disabled="busy" @click="router.push('/applications')">
      返回应用管理
    </button>
  </PageActions>
  <ActionError :error="error" title="应用配置未完成" />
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
        <button v-if="mayEdit" class="primary icon-label" :disabled="!canSave" @click="save">
          <AppIcon name="check" />保存配置
        </button>
      </div>
    </header>

    <p v-if="!snapshot.plan.loginPermissionCode" class="muted">该应用尚未登记登录资格，配置仅供查看。</p>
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
          <label v-for="item in preview" :key="apiKey(item)" class="check">
            <input v-model="importSelection" type="checkbox" :value="apiKey(item)"
              :disabled="!editable || !may('/import') || busy" />
            {{ apiKey(item) }}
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
                  :title="!canRemoveDraftApi(item) ? '请先解除草稿中的权限映射' : ''"
                  @click="removeDraftApi(item)">移除草稿 API</button>
              </td>
            </tr>
            <tr v-if="!draft.apis.length"><td colspan="4" class="empty">尚未登记 API</td></tr>
          </tbody>
        </table>
      </div>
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
        <div v-if="permission && permission.code === draft.loginPermissionCode" class="permission-form">
          <label>权限编码<input :value="permission.code" disabled /></label>
          <label>权限名称<input :value="permission.name" disabled /></label>
          <p class="muted">登录资格由系统创建，仅用于进入应用。在「角色授权」中将它授给角色。</p>
        </div>
        <div v-else-if="permission" class="permission-form">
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
            <label>上级菜单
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
            <p v-if="!draft.apis.length" class="muted">
              {{ permission.type === 'API'
                ? '启用接口权限需要至少一个已启用的接口。可先停用这项权限，或到「API 接口」登记后再关联。'
                : '菜单和按钮可以先保存。需要控制接口访问时，再到「API 接口」登记并关联。' }}
            </p>
          </fieldset>
          <button v-if="!existingPermissions.has(permission) && mayEdit" class="text-button danger"
            :disabled="!editable || busy" @click="removePermission">移除草稿权限</button>
        </div>
      </div>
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
      <ActionError :error="roleError" title="角色未创建" />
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
  grid-template-columns: minmax(95px, .8fr) minmax(210px, 3fr) auto;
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
.configuration-section table { margin-top: 12px; }
.route-path { overflow-wrap: anywhere; }
.import-preview { margin: 16px 0; padding: 16px; background: #f4f7fc; border-radius: 8px; }
.permission-editor { display: grid; grid-template-columns: minmax(185px, 28%) 1fr; gap: 20px; margin: 16px 0; }
.permission-list { max-height: 470px; overflow-y: auto; border: 1px solid #e5ebf4; border-radius: 8px; }
.permission-choice { display: block; text-align: left; flex: 1; min-width: 0; overflow-wrap: anywhere; padding: 12px 14px; border: 0; border-bottom: 1px solid #edf1f6; background: white; color: #34506f; }
.permission-choice small { display: block; margin-top: 4px; font-size: 11px; color: #526a8c; }
.permission-choice.selected { background: #eef3ff; color: #315ff2; }
/* 首行独立字段不留顶距。同一行的类型与上级菜单沿用相同间距。 */
.permission-form > label:first-child { margin-top: 0; }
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
