<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { api, canRoute, notify, session, refreshSession } from '../api.js'
import { errorText } from '../lib/presentation.js'
import PageActions from '../components/PageActions.vue'
import AppIcon from '../components/AppIcon.vue'
import Modal from '../components/Modal.vue'

const route = useRoute(), router = useRouter()
const systemPath = '/systems/' + route.params.id
const prefix = systemPath + '/onboarding'
const template = '/systems/{id}/onboarding'
let active = true
let existingPermissions = new WeakSet()
const sections = [
  { id: 'apis', name: 'API 接口' },
  { id: 'permissions', name: '菜单与权限' },
  { id: 'roles', name: '角色授权' },
  { id: 'login', name: '登录设置' },
]
const section = ref('apis'), busy = ref(false), snapshot = ref(null), draft = ref(null), error = ref('')
const openApiDocument = ref(''), preview = ref([]), importSelection = ref([]), overwrite = ref(false)
const selectedPermission = ref(0), selectedRole = ref(''), report = ref(null)
const testAccount = ref(''), testPassword = ref(''), diagnosticPlan = ref('')
const denied = ref(false), stale = ref(false), initialDraft = ref('')
const roleForm = ref(null), roleError = ref(''), roleCreateDenied = ref(false)
const pendingRole = ref(null), roleSelect = ref(null), retryRoleRead = ref(null)
const methods = ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'HEAD', 'OPTIONS']
const apiForm = ref({ method: 'GET', path: '', operationId: '' })
const copy = (value) => JSON.parse(JSON.stringify(value))
const administrator = () => session.me?.user.managementLevel === 5
const canRead = computed(() => administrator() && canRoute('GET', template, true))
const may = (suffix) => canRead.value && canRoute('POST', template + suffix, true)
const editable = computed(() =>
  may('/complete') && !denied.value && !stale.value && !pendingRole.value,
)
const canWriteRoles = computed(() => editable.value && canRoute('PUT', '/roles/{id}/permissions', true))
const canCreateRole = computed(() => canWriteRoles.value && canRoute('POST', '/roles', true) && !busy.value)
const permission = computed(() => draft.value?.permissions[selectedPermission.value])
const grant = computed(() =>
  draft.value?.roleGrants.find((item) => item.roleId === Number(selectedRole.value)),
)
const apiKey = (item) => item.method + ' ' + item.path
const baseline = computed(() => snapshot.value?.plan)
const currentReport = computed(() => report.value && diagnosticPlan.value === JSON.stringify(draft.value))
const dirty = computed(() => draft.value && baseline.value && JSON.stringify(draft.value) !== initialDraft.value)
const needsLoginSetup = computed(() => !!draft.value && !baseline.value?.loginPermissionCode)
const hasLoginGrant = computed(() =>
  snapshot.value?.roles.some((role) => role.enabled && baseline.value.roleGrants.some((item) =>
    item.roleId === role.id && item.permissionCodes.includes(baseline.value.loginPermissionCode),
  )),
)
const canSave = computed(() => editable.value && !busy.value && (dirty.value || needsLoginSetup.value))
const canOpenLogin = computed(() =>
  editable.value && !busy.value && !dirty.value && !needsLoginSetup.value && hasLoginGrant.value &&
  snapshot.value?.system.enabled && snapshot.value.system.connectionStatus === 'PENDING',
)
const canCloseLogin = computed(() =>
  canRead.value && canRoute('PATCH', '/systems/{id}', true) && !busy.value &&
  !dirty.value && !stale.value && !pendingRole.value &&
  snapshot.value?.system.connectionStatus === 'CONNECTED',
)
const loginAvailable = computed(() =>
  snapshot.value?.system.enabled && snapshot.value.system.connectionStatus === 'CONNECTED',
)
const changes = computed(() => {
  if (!draft.value || !baseline.value) return []
  const result = []
  const old = new Map(baseline.value.roleGrants.map((item) => [item.roleId, item.permissionCodes]))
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
function acceptSnapshot(result) {
  const permissionCode = permission.value?.code
  snapshot.value = result
  draft.value = copy(result.plan)
  existingPermissions = new WeakSet(draft.value.permissions)
  if (!draft.value.loginPermissionCode) {
    if (!draft.value.permissions.some((item) => item.code === 'LOGIN')) {
      draft.value.permissions.push({
        code: 'LOGIN', name: '登录应用', type: 'BUTTON', parentCode: null, enabled: true, apiKeys: [],
      })
    }
    draft.value.loginPermissionCode = 'LOGIN'
  }
  initialDraft.value = JSON.stringify(draft.value)
  selectedPermission.value = Math.max(0, draft.value.permissions.findIndex((item) => item.code === permissionCode))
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
    const result = await api(prefix + '/import', 'POST', { document: openApiDocument.value })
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
async function fileSelected(event) {
  const file = event.target.files[0]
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
  if (!editable.value || !may('/import') || busy.value) return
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
  if (!editable.value || busy.value) return
  const used = new Set(draft.value.permissions.map((item) => item.code))
  let index = 1
  while (used.has('permission-' + index)) index++
  draft.value.permissions.push({ code: 'permission-' + index, name: '新增权限', type: 'BUTTON', parentCode: null, enabled: true, apiKeys: [] })
  selectedPermission.value = draft.value.permissions.length - 1
}

/** 新权限更改编码时，草稿里的显式关联仍指向同一项。 */
function changePermissionCode(event) {
  const selected = permission.value
  if (!editable.value || busy.value || !selected || existingPermissions.has(selected)) return
  const code = event.target.value.trim()
  const previous = selected.code
  error.value = ''
  if (!/^[A-Za-z0-9][A-Za-z0-9_.-]{0,99}$/.test(code) ||
      draft.value.permissions.some((item) => item !== selected && item.code === code)) {
    event.target.value = previous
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
  if (!editable.value || busy.value || !selected || existingPermissions.has(selected)) return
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
function toggle(list, value, selected) {
  const index = list.indexOf(value)
  if (selected && index < 0) list.push(value)
  else if (!selected && index >= 0) list.splice(index, 1)
}

/** 检查结果分别标明配置有效、协议成功/失败及待启用。 */
async function check() {
  if (!may('/check') || busy.value) return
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
    const body = { plan: planForRequest() }
    if (account) Object.assign(body, { testAccount: account, testPassword: password })
    diagnosticPlan.value = JSON.stringify(draft.value)
    const result = await api(prefix + '/check', 'POST', body)
    if (active) report.value = result
  } catch (e) {
    if (active) error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

function planForRequest() {
  return { ...copy(draft.value), entryUrl: draft.value.entryUrl?.trim() || null }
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
    created = await api('/roles', 'POST', { code, name, type: 'GLOBAL_CUSTOM' })
  } catch (e) {
    if (active) {
      roleError.value = errorText(e)
      roleCreateDenied.value = e.status === 403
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
function configurationWithoutRole(result, roleId) {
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
  if (!created || busy.value || !canRead.value) return
  busy.value = true
  error.value = ''
  try {
    const fresh = await api(prefix)
    if (!active) return
    const role = fresh.roles.find(role => role.id === created.id)
    const createdGrant = fresh.plan.roleGrants.find(grant => grant.roleId === created.id)
    if (!role || ['code', 'name', 'type', 'enabled'].some(field => role[field] !== created[field]) ||
        !createdGrant ||
        createdGrant.permissionCodes.length ||
        configurationWithoutRole(fresh, created.id) !== configurationWithoutRole(snapshot.value)) {
      pendingRole.value = null
      stale.value = true
      error.value = '角色已创建。配置已变化，请重新读取应用配置。'
      return
    }
    const initial = JSON.parse(initialDraft.value)
    for (const plan of [initial, draft.value]) {
      plan.baseFingerprint = fresh.plan.baseFingerprint
      plan.roleGrants.push(copy(createdGrant))
    }
    initialDraft.value = JSON.stringify(initial)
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

/** 保存草稿和允许统一登录分别由各自按钮提交。 */
async function save(activate = false) {
  if (activate ? !canOpenLogin.value : !canSave.value) return
  busy.value = true
  error.value = ''
  try {
    const result = await api(prefix + '/complete', 'POST', { plan: planForRequest(), activate })
    if (!active) return
    acceptSnapshot(result)
    notify(activate ? '已允许应用登录。' : '应用配置已保存。')
  } catch (e) {
    if (active) {
      error.value = errorText(e)
      if (e.status === 403) denied.value = true
      if (e.status === 409 && e.code === 'ONBOARDING_STALE') stale.value = true
    }
    return
  } finally {
    busy.value = false
  }
  try {
    await refreshSession()
  } catch (e) {
    if (active) notify('配置已保存。身份权限刷新失败，请重新读取配置。' + (e.requestId ? ' · 请求号 ' + e.requestId : ''))
  }
}

/** 暂停统一登录时保留应用启用状态及授权配置。 */
async function closeLogin() {
  if (!canCloseLogin.value) return
  busy.value = true
  error.value = ''
  try {
    const system = await api(systemPath, 'PATCH', { connectionStatus: 'PENDING' })
    if (!active) return
    snapshot.value.system = system
    stale.value = true
    notify('已暂停应用登录。')
    const fresh = await api(prefix)
    if (active) acceptSnapshot(fresh)
  } catch (e) {
    if (active) error.value = errorText(e)
  } finally {
    busy.value = false
  }
}

/** 手工登记稳定路由，选择填写的操作标识用于外部实际鉴权。 */
function addApi() {
  if (!editable.value || busy.value) return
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

function isNewApi(item) {
  return !baseline.value.apis.some((saved) => apiKey(saved) === apiKey(item))
}

function canRemoveDraftApi(item) {
  const key = apiKey(item)
  return isNewApi(item) &&
    !draft.value.operations.some((operation) => apiKey(operation) === key) &&
    !draft.value.permissions.some((permission) => permission.apiKeys.includes(key))
}

function removeDraftApi(item) {
  if (editable.value && !busy.value && canRemoveDraftApi(item)) {
    draft.value.apis = draft.value.apis.filter((api) => api !== item)
  }
}

function leaving() {
  return !dirty.value || window.confirm('配置有未保存的更改，确定离开？')
}
function beforeUnload(event) {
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
  <p v-if="error" class="error" role="alert">{{ error }}</p>
  <section v-if="draft && canRead" class="card panel application-configuration">
    <header class="configuration-header">
      <div>
        <div class="application-label">
          <span class="mono">{{ snapshot.system.code }}</span>
          <span v-if="!snapshot.system.enabled" class="badge">已停用</span>
          <span class="badge" :class="{ green: loginAvailable }">
            {{ loginAvailable ? '可登录' : '不可登录' }}
          </span>
        </div>
        <h2>{{ snapshot.system.name }}</h2>
      </div>
      <button class="primary icon-label" :disabled="!canSave" @click="save()">
        <AppIcon name="check" />保存配置
      </button>
    </header>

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
        <button type="submit" class="secondary" :disabled="!editable || busy">添加 API</button>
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
        <button class="secondary" :disabled="!editable || !may('/import') || !openApiDocument.trim() || busy" @click="parse">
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
          <button class="primary" :disabled="!editable || !may('/import') || !importSelection.length || busy"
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
                <button v-if="isNewApi(item)" class="text-button danger"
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
                    @change="item.permissionRoles = $event.target.value.split(',').map(value => value.trim()).filter(Boolean)"
                  />
                </td>
                <td>
                  <button class="text-button danger" :disabled="!editable || busy"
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
        <button class="secondary" :disabled="!editable || busy" @click="addPermission">新增权限</button>
      </div>
      <div class="permission-editor">
        <div class="permission-list">
          <button v-for="(item, index) in draft.permissions" :key="index"
            class="permission-choice" :class="{ selected: selectedPermission === index }"
            :aria-pressed="selectedPermission === index" @click="selectedPermission = index">
            {{ item.name }}<small>{{ item.type }} · {{ item.code }}</small>
          </button>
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
            <label>上级菜单
              <select v-model="permission.parentCode" :disabled="!editable || busy">
                <option :value="null">无上级</option>
                <option v-for="item in draft.permissions.filter(item => item.type === 'MENU' && item.code !== permission.code)"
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
                @change="toggle(permission.apiKeys, apiKey(item), $event.target.checked)" />
              {{ apiKey(item) }}
            </label>
            <p v-if="!draft.apis.length" class="muted">请先到「API 接口」登记接口。</p>
          </fieldset>
          <button v-if="!existingPermissions.has(permission)" class="text-button danger"
            :disabled="!editable || busy" @click="removePermission">移除草稿权限</button>
        </div>
      </div>
      <label>独立登录资格
        <select v-model="draft.loginPermissionCode" :disabled="!editable || busy">
          <option v-for="item in draft.permissions.filter(item => item.enabled && item.type !== 'API' && !item.apiKeys.length)"
            :key="item.code" :value="item.code">{{ item.name }} · {{ item.code }}</option>
        </select>
      </label>
      <p class="muted">登录资格使用独立的菜单或按钮权限，需在「角色授权」中明确授给角色。</p>
    </section>

    <section v-else-if="section === 'roles'" class="configuration-section" aria-labelledby="roles-heading">
      <div class="section-heading">
        <h3 id="roles-heading">角色授权</h3>
        <button class="secondary" :disabled="!canCreateRole" @click="openRoleForm">新增角色</button>
      </div>
      <button v-if="pendingRole" ref="retryRoleRead" class="secondary"
        :disabled="busy || !canRead" @click="refreshCreatedRole">重新读取角色</button>
      <label>当前配置角色
        <select ref="roleSelect" v-model="selectedRole" :disabled="busy">
          <option v-for="role in snapshot.roles" :key="role.id" :value="String(role.id)">
            {{ role.name }} · {{ role.code }}{{ role.enabled ? '' : '（已停用）' }}
          </option>
        </select>
      </label>
      <fieldset v-if="grant">
        <legend>该角色在当前应用的权限</legend>
        <div class="grant-grid">
          <label v-for="item in draft.permissions" :key="item.code" class="check">
            <input :checked="grant.permissionCodes.includes(item.code)" type="checkbox"
              :disabled="!canWriteRoles || busy || (!item.enabled && !grant.permissionCodes.includes(item.code))"
              @change="toggle(grant.permissionCodes, item.code, $event.target.checked)" />
            {{ item.name }}（{{ item.code }}）
          </label>
        </div>
      </fieldset>
      <details v-if="changes.length" open>
        <summary>本次角色权限变更</summary>
        <div v-for="item in changes" :key="item.roleId" class="change-row">
          <strong>{{ item.name }}</strong>
          <p v-if="item.added.length">新增权限 {{ item.added.join('、') }}</p>
          <p v-if="item.removed.length">撤回权限 {{ item.removed.join('、') }}</p>
        </div>
      </details>
      <p v-if="!canRoute('PUT', '/roles/{id}/permissions', true)" class="muted">
        当前账号没有配置角色权限的 API 资格。
      </p>
      <p class="muted">人员角色分配在人员管理中完成。应用负责本地人员绑定和业务身份。</p>
    </section>

    <section v-else class="configuration-section" aria-labelledby="login-heading">
      <h3 id="login-heading">登录设置</h3>
      <label>应用地址（可选）
        <input v-model="draft.entryUrl" type="url" maxlength="512"
          :disabled="!editable || busy" placeholder="https://example.com" />
      </label>
      <p class="muted">
        配置地址后，允许该网址的精确 Origin 调用外部身份接口。
        当前登录资格为 <strong>{{ draft.loginPermissionCode }}</strong>。
      </p>
      <button v-if="snapshot.system.connectionStatus === 'PENDING'" class="primary"
        :disabled="!canOpenLogin" @click="save(true)">允许登录</button>
      <button v-else class="secondary" :disabled="!canCloseLogin" @click="closeLogin">暂停登录</button>
      <p v-if="dirty || needsLoginSetup" class="muted">更改登录设置前，请先保存配置。</p>
      <p v-else-if="!snapshot.system.enabled" class="muted">
        {{ snapshot.system.connectionStatus === 'PENDING'
          ? '请先在应用列表启用应用，再允许登录。'
          : '应用已停用。重新启用后，有登录资格的员工可以登录。需要更改这项设置时，可先暂停登录。' }}
      </p>
      <p v-else-if="snapshot.system.connectionStatus === 'PENDING' && !hasLoginGrant" class="muted">
        请先给至少一个启用的角色授予登录资格并保存。
      </p>
      <details v-if="may('/check')">
        <summary>可选接入诊断</summary>
        <p class="muted">可检查当前草稿是否满足登录条件。填写专用账号后，也可验证已保存配置的统一登录。</p>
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
          <p>{{ report.configurationValid ? '配置满足登录条件' : '配置待修正' }}</p>
          <ul v-if="report.errors.length"><li v-for="item in report.errors" :key="item">{{ item }}</li></ul>
          <p v-for="item in report.protocolChecks" :key="item.code">
            {{ item.message }} <small v-if="item.httpStatus">HTTP {{ item.httpStatus }}</small>
          </p>
        </div>
      </details>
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
      <p class="muted">创建全局自定义角色。创建后可以为它选择当前应用的权限。</p>
      <p v-if="roleError" class="error" role="alert">{{ roleError }}</p>
      <footer class="dialog-actions">
        <button type="button" class="secondary" :disabled="busy" @click="roleForm = null">取消</button>
        <button class="primary"
          :disabled="!canCreateRole || roleCreateDenied || !roleForm.code.trim() || !roleForm.name.trim()">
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
.configuration-section table { margin-top: 12px; }
.route-path { overflow-wrap: anywhere; }
.import-preview, .check-results { margin: 16px 0; padding: 16px; background: #f4f7fc; border-radius: 8px; }
.check-results small { color: #6a7e9b; }
.permission-editor { display: grid; grid-template-columns: minmax(185px, 28%) 1fr; gap: 20px; margin: 16px 0; }
.permission-list { max-height: 470px; overflow-y: auto; border: 1px solid #e5ebf4; border-radius: 8px; }
.permission-choice { display: block; text-align: left; width: 100%; padding: 12px 14px; border: 0; border-bottom: 1px solid #edf1f6; background: white; color: #34506f; }
.permission-choice small { display: block; margin-top: 4px; font-size: 11px; color: #526a8c; }
.permission-choice.selected { background: #eef3ff; color: #315ff2; }
.permission-form label:first-child { margin-top: 0; }
.grant-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 16px; }
.change-row { border-bottom: 1px solid #e8eef6; padding: 12px 0; font-size: 13px; }
@media (max-width: 920px) {
  .api-form { grid-template-columns: 1fr 1fr; }
  .api-form button { justify-self: start; }
}
@media (max-width: 620px) {
  .application-configuration { padding: 18px; }
  .configuration-header { align-items: flex-start; flex-direction: column; gap: 12px; }
  .permission-editor, .configuration-fields, .grant-grid, .api-form { grid-template-columns: 1fr; gap: 10px; }
}
</style>
