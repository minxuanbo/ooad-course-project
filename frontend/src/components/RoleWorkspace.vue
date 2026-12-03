<script setup>
import { ref, onMounted, onUnmounted, watch } from 'vue'
import { api, canRoute, notify, refreshSession, session } from '../api.js'
import { errorText, organizationRows, RequestGeneration } from '../lib/presentation.js'
import Modal from './Modal.vue'
import Pagination from './Pagination.vue'
import CollectionEditor from './CollectionEditor.vue'
import MemberList from './MemberList.vue'
import AppIcon from './AppIcon.vue'
import PageActions from './PageActions.vue'

const props = defineProps({ department: Object })
defineEmits(['close'])

const departmentRoleType = 'DEPARTMENT_CUSTOM'
const globalRoleType = 'GLOBAL_CUSTOM'
const members = ref(null), roleType = ref('')
const typeNames = { SYSTEM_BUILTIN: '系统内置', APPLICATION_PRESET: '应用预置', DEPARTMENT_CUSTOM: '部门自定义', GLOBAL_CUSTOM: '全局自定义' }
const isAdministrator = () => session.me?.user.globalScope && session.me?.user.managementLevel === 5

/** 管理部门角色须具备可信根有效五级及对应API，节点入口还需校验角色归属。 */
function canDefine(role, method, path) {
  if (!canRoute(method, path, true)) return false
  if (props.department &&
    (role.type !== departmentRoleType || role.ownerDepartmentId !== props.department.id)) return false
  return role.type !== departmentRoleType || isAdministrator()
}

/** 节点入口的创建对象为所属部门角色，要求可信根有效五级。 */
function canCreateRole() {
  return canRoute('POST', '/roles', true) && (!props.department || isAdministrator())
}

const rows = ref([]),
  q = ref(''),
  enabled = ref(''),
  page = ref(0),
  total = ref(0),
  busy = ref(false),
  error = ref(''),
  editing = ref(null),
  assigning = ref(null),
  saving = ref(false)
const form = ref({ code: '', name: '', enabled: true }),
  actionError = ref('')
const ownerDirectory = ref(null)
const ownerDirectoryError = ref('')
const confirmChange = ref(false)
const actionDenied = ref(false)
const toggling = ref(null)
const generation = new RequestGeneration()
const levels = { 5: '系统管理员', 4: '公司领导', 3: '部门经理', 2: '项目经理', 1: '普通员工' }
/** 列表由数据库搜索、计数与分页，权限定义读取与候选独立。 */
async function load(next = 0) {
  if (!canRoute('GET', '/roles')) return
  const version = generation.next()
  busy.value = true
  error.value = ''
  rows.value = []
  try {
    const query = new URLSearchParams({ page: next, size: 20, q: q.value.trim() })
    if (enabled.value !== '') query.set('enabled', enabled.value)
    if (props.department) {
      query.set('type', departmentRoleType)
      query.set('ownerDepartmentId', String(props.department.id))
    } else if (roleType.value) {
      query.set('type', roleType.value)
    }
    const result = await api('/roles?' + query)
    if (generation.current(version)) {
      rows.value = result.items
      total.value = result.total
      page.value = next
    }
  } catch (e) {
    if (generation.current(version)) error.value = errorText(e)
  } finally {
    if (generation.current(version)) busy.value = false
  }
}
function edit(role = null) {
  if (role ? !canDefine(role, 'PATCH', '/roles/{id}') : !canCreateRole()) return
  ownerDirectory.value = null
  ownerDirectoryError.value = ''
  editing.value = role || { create: true }
  form.value = {
    code: role?.code || '',
    name: role?.name || '',
    enabled: role?.enabled ?? true,
    type: role?.type ?? (props.department ? departmentRoleType : globalRoleType),
    ownerDepartmentId: '',
  }
  actionError.value = ''
  actionDenied.value = false
  confirmChange.value = false
}

function closeEditor() {
  editing.value = null
  ownerDirectory.value = null
}

/** 两个部门目录独立授权，优先使用部门树读取能力。 */
function departmentDirectoryPath() {
  if (canRoute('GET', '/departments/tree')) return '/departments/tree'
  return canRoute('GET', '/departments') ? '/departments' : null
}

function ownerLookupKey(path) {
  return JSON.stringify([session.token, path])
}

function currentOwnerDirectory() {
  const path = departmentDirectoryPath()
  if (!path || !isAdministrator()) return null
  return ownerDirectory.value?.key === ownerLookupKey(path) ? ownerDirectory.value : null
}

/** 仅当全局入口选中部门角色才查询所属部门，忽略旧弹窗和旧能力的晚响应。 */
async function loadOwnerDepartments() {
  const path = departmentDirectoryPath()
  if (!path || !isAdministrator() || props.department ||
    !editing.value?.create || form.value.type !== departmentRoleType) return
  const current = currentOwnerDirectory()
  if (current?.loading || current?.items) return

  ownerDirectoryError.value = ''
  ownerDirectory.value = { key: ownerLookupKey(path), items: null, loading: true }
  const lookup = ownerDirectory.value
  try {
    const departments = await api(path)
    if (currentOwnerDirectory() === lookup) lookup.items = organizationRows(departments)
  } catch (e) {
    if (ownerDirectory.value === lookup) ownerDirectoryError.value = errorText(e)
  } finally {
    if (ownerDirectory.value === lookup) lookup.loading = false
  }
}

function selectCreateType(type) {
  form.value.type = type
  form.value.ownerDepartmentId = ''
  if (type === departmentRoleType) return loadOwnerDepartments()
}

function canSaveCreation() {
  if (!canCreateRole()) return false
  if (props.department || form.value.type !== departmentRoleType) return true
  return currentOwnerDirectory()?.items?.some(
    (department) => department.id === Number(form.value.ownerDepartmentId),
  ) === true
}

/** 自定义角色只能创建空权限定义，级别不接收用户输入。 */
async function save() {
  const role = editing.value
  if (actionDenied.value || saving.value || !role) return
  const creating = role.create
  if (creating ? !canSaveCreation() : !canDefine(role, 'PATCH', '/roles/{id}')) return
  if (!creating && !confirmChange.value) {
    confirmChange.value = true
    return
  }
  saving.value = true
  actionError.value = ''
  const departmental = props.department || form.value.type === departmentRoleType
  const ownerDepartmentId = props.department?.id ?? Number(form.value.ownerDepartmentId)
  try {
    await api(
      creating ? '/roles' : `/roles/${role.id}`,
      creating ? 'POST' : 'PATCH',
      creating
        ? {
            code: form.value.code.trim(),
            name: form.value.name.trim(),
            type: departmental ? departmentRoleType : globalRoleType,
            ...(departmental ? { ownerDepartmentId } : {}),
          }
        : { name: form.value.name.trim(), enabled: form.value.enabled },
    )
    closeEditor()
    notify('角色定义已保存。')
    await refreshSession()
    await load(page.value)
  } catch (e) {
    actionError.value = errorText(e)
    if (e.status === 403) {
      actionDenied.value = true
      await load(page.value)
    } else if (creating && departmental && !props.department && e.status === 404) {
      ownerDirectory.value = null
      form.value.ownerDepartmentId = ''
      await loadOwnerDepartments()
    }
  } finally {
    saving.value = false
  }
}
async function saved() {
  assigning.value = null
  await refreshSession()
  load(page.value)
}
/** 独立启停入口先展示影响，确认后仅提交状态，不连带覆盖名称。 */
function openToggle(role) {
  if (saving.value || !canDefine(role, 'PATCH', '/roles/{id}')) return
  toggling.value = role
  actionError.value = ''
  actionDenied.value = false
}
async function toggleRole() {
  if (!toggling.value || saving.value || actionDenied.value ||
    !canDefine(toggling.value, 'PATCH', '/roles/{id}')) return
  saving.value = true
  actionError.value = ''
  try {
    await api(`/roles/${toggling.value.id}`, 'PATCH', { enabled: !toggling.value.enabled })
    toggling.value = null
    notify('角色状态已更新。')
    await refreshSession()
    await load(page.value)
  } catch (e) {
    actionError.value = errorText(e)
    if (e.status === 403) {
      actionDenied.value = true
      await load(page.value)
    }
  } finally {
    saving.value = false
  }
}
function resetFilters() {
  q.value = ''
  enabled.value = ''
  roleType.value = ''
  load(0)
}
/** 本人能力确认撤回时关闭已读权限表单；临时暂停仍保留草稿。 */
watch(
  [() => session.authorizationUnavailable, () => canRoute('GET', '/roles/{id}/permissions')],
  ([suspended, readable]) => {
    if (!suspended && !readable) assigning.value = null
  },
)
onMounted(() => load())
onUnmounted(() => {
  generation.cancel()
  ownerDirectory.value = null
})
</script>
<template>
  <component
    :is="department ? Modal : 'div'"
    v-bind="department ? { title: department.name + ' · 部门自定义角色', drawer: true } : {}"
    @close="$emit('close')"
  >
    <div :class="{ 'department-role-actions': department }">
      <PageActions :inline="!!department" :busy="busy || saving" @refresh="load(page)">
        <button
          class="primary role-create"
          :disabled="busy || saving || !canCreateRole()"
          :title="!canCreateRole() ? '没有新建角色的权限' : ''"
          @click="edit()"
        >
          <AppIcon name="plus" />{{ department ? '新建部门角色' : '新建角色' }}
        </button>
      </PageActions>
    </div>
    <section class="card panel" :class="{ 'department-role-catalog': department }">
      <form class="toolbar" @submit.prevent="load(0)">
        <label>
          搜索角色
          <input v-model="q" maxlength="100" placeholder="名称或编码" />
        </label>
        <label>
          角色状态
          <select v-model="enabled">
            <option value="">全部</option>
            <option value="true">启用</option>
            <option value="false">停用</option>
          </select>
        </label>
        <label v-if="!department">
          角色类型
          <select v-model="roleType">
            <option value="">全部类型</option>
            <option v-for="(name, type) in typeNames" :key="type" :value="type">{{ name }}</option>
          </select>
        </label>
        <button class="primary" :disabled="busy">查询</button
        ><button type="button" class="text-button" :disabled="busy" @click="resetFilters">
          重置
        </button>
      </form>
      <p v-if="error" class="error card panel" role="alert">
        {{ error }}
        <button class="secondary" @click="load(page)">重试</button>
      </p>
      <div class="table-scroll">
        <table>
          <thead>
            <tr>
              <th>角色名称</th>
              <th>角色编码</th>
              <th>来源 / 适用范围</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="role in rows" :key="role.id">
              <td>
                <strong>{{ role.name }}</strong>
              </td>
              <td class="mono">{{ role.code }}</td>
              <td>
                <span class="badge" :class="{ blue: role.managementLevel }">{{
                  levels[role.managementLevel] || typeNames[role.type] || '全局自定义'
                }}</span><small v-if="role.ownerDepartmentName" class="role-owner">{{ role.ownerDepartmentName }}及下级</small><small v-else-if="role.applicationName" class="role-owner">{{ role.applicationName }}</small>
              </td>
              <td>
                <span class="role-status" :class="{ off: !role.enabled }">
                  {{ role.enabled ? '启用' : '已停用' }}
                </span>
              </td>
              <td>
                <button
                  class="text-button"
                  :disabled="saving || !canRoute('GET', '/users')"
                  :title="!canRoute('GET', '/users') ? '没有查看角色成员的权限' : ''"
                  @click="members = role"
                >
                  查看成员
                </button>
                <button
                  class="text-button"
                  :disabled="saving || !canRoute('GET', '/roles/{id}/permissions')"
                  :title="!canRoute('GET', '/roles/{id}/permissions') ? '没有读取角色权限的权限' : ''"
                  @click="assigning = role"
                >
                  {{ canDefine(role, 'PUT', '/roles/{id}/permissions') ? '配置权限' : '查看权限' }}
                </button>
                <button
                  class="text-button"
                  :disabled="saving || !canDefine(role, 'PATCH', '/roles/{id}')"
                  :title="!canDefine(role, 'PATCH', '/roles/{id}') ? '没有维护此角色定义的权限' : ''"
                  @click="edit(role)"
                >
                  编辑
                </button>
                <button
                  class="text-button"
                  :class="{ danger: role.enabled }"
                  :disabled="saving || !canDefine(role, 'PATCH', '/roles/{id}')"
                  :title="!canDefine(role, 'PATCH', '/roles/{id}') ? '没有维护此角色状态的权限' : ''"
                  @click="openToggle(role)"
                >
                  {{ role.enabled ? '停用' : '启用' }}
                </button>
              </td>
            </tr>
            <tr v-if="!rows.length">
              <td colspan="5" class="empty">
                {{ busy ? '正在读取角色…' : error ? '角色读取失败' : '暂无匹配角色' }}
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <Pagination :page="page" :size="20" :total="total" :busy="busy" @change="load" />
      <div class="role-footnote">
        <AppIcon
          name="info"
        />{{ department
          ? '部门角色在所属部门及下级适用。获准的管理者可从员工名单调整人员角色。'
          : '可在这里或从所属部门节点管理部门角色。角色改名不改变授予级别。' }}
      </div>
    </section>
  </component>
  <Modal
    v-if="editing"
    :title="editing.create ? (department ? '新建部门角色' : '新建空权限角色') : '编辑角色定义'"
    :busy="saving"
    @close="closeEditor"
  >
    <form @submit.prevent="save" @input="confirmChange = false" @change="confirmChange = false">
      <label>
        角色编码
        <input v-model="form.code" required maxlength="100" :disabled="!editing.create" />
      </label>
      <label>
        角色名称
        <input v-model="form.name" required maxlength="100" />
      </label>
      <template v-if="editing.create && !department">
        <label>
          角色类型
          <select :value="form.type" @change="selectCreateType($event.target.value)">
            <option :value="globalRoleType">全局自定义</option>
            <option
              v-if="isAdministrator()"
              :value="departmentRoleType"
              :disabled="!departmentDirectoryPath()"
            >
              部门自定义
            </option>
          </select>
        </label>
        <p v-if="isAdministrator() && !departmentDirectoryPath()" class="muted">
          新建部门角色需要部门目录读取权限。
        </p>
        <template v-if="form.type === departmentRoleType">
          <label>
            所属部门
            <select v-model="form.ownerDepartmentId" required
              :disabled="saving || !currentOwnerDirectory()?.items?.length">
              <option value="" disabled>选择所属部门</option>
              <option
                v-for="item in currentOwnerDirectory()?.items || []"
                :key="item.id"
                :value="item.id"
              >
                {{ '　'.repeat(item.depth) + item.name }}
              </option>
            </select>
          </label>
          <p v-if="currentOwnerDirectory()?.loading" role="status">正在读取部门目录…</p>
          <p v-if="ownerDirectoryError" class="error" role="alert">
            {{ ownerDirectoryError }}
          </p>
          <p v-if="currentOwnerDirectory()?.items?.length === 0" class="muted">没有可选部门。</p>
          <button
            v-if="isAdministrator() && departmentDirectoryPath() &&
              !currentOwnerDirectory()?.loading && !currentOwnerDirectory()?.items"
            type="button"
            class="secondary"
            @click="loadOwnerDepartments"
          >
            读取所属部门
          </button>
        </template>
      </template>
      <p v-else-if="department || editing.type === departmentRoleType" class="muted">
        所属部门 {{ department?.name ?? editing.ownerDepartmentName ?? editing.ownerDepartmentId }}
      </p>
      <label v-if="!editing.create" class="checkbox-label">
        <input v-model="form.enabled" type="checkbox" />
        启用角色
      </label>
      <p class="muted">停用角色保留人员关联，但不贡献有效权限，不改变账号自身启用状态。</p>
      <p v-if="actionError" class="error" role="alert">{{ actionError }}</p>
      <p v-if="actionDenied" class="error">
        权限或范围已变化，本次操作已禁用；请关闭弹窗并刷新后重新进入。
      </p>
      <p v-if="confirmChange && !actionDenied" class="pending-query" role="alert">
        角色定义为共享配置，改名或启停将影响全部持有者。请核对上方字段后确认保存。
      </p>
      <footer class="dialog-actions">
        <button type="button" class="secondary" :disabled="saving" @click="closeEditor">
          取消
        </button>
        <button
          class="primary"
          :disabled="actionDenied || saving || !form.name.trim() ||
            (editing.create ? !canSaveCreation() : !canDefine(editing, 'PATCH', '/roles/{id}'))"
        >
          {{ confirmChange ? '确认保存共享配置' : '保存' }}
        </button>
      </footer>
    </form>
  </Modal>
  <CollectionEditor
    v-if="assigning"
    :key="assigning.id"
    :title="assigning.name + ' · 权限配置'"
    kind="permissions"
    :read-path="`/roles/${assigning.id}/permissions`"
    :save-path="`/roles/${assigning.id}/permissions`"
    :readonly="!canDefine(assigning, 'PUT', '/roles/{id}/permissions')"
    @close="assigning = null"
    @saved="saved"
  />
  <MemberList v-if="members" :key="members.id" :role="members" @close="members = null" />
  <Modal
    v-if="toggling"
    :title="toggling.enabled ? '停用这个角色？' : '启用这个角色？'"
    :busy="saving"
    @close="toggling = null"
    ><strong>{{ toggling.name }}</strong>
    <p>修改影响全部持有该角色的人员，已分配关系会保留。最后完整维护者受保护。</p>
    <p v-if="actionError" class="error" role="alert">{{ actionError }}</p>
    <p v-if="actionDenied" class="error">权限或范围已变化，请关闭后重新进入。</p>
    <footer class="dialog-actions">
      <button class="secondary" :disabled="saving" @click="toggling = null">取消</button
      ><button
        class="primary"
        :disabled="saving || actionDenied || !canDefine(toggling, 'PATCH', '/roles/{id}')"
        @click="toggleRole"
      >
        {{ toggling.enabled ? '确认停用' : '确认启用' }}
      </button>
    </footer></Modal
  >
</template>
<style scoped>
.role-owner { display: block; margin-top: 5px; font-size: 11px; color: #8c9db7; }
.panel {
  padding: 0;
}
.toolbar {
  padding: 20px 22px;
  margin: 0;
}
.toolbar label {
  font-size: 11px;
  color: #8c9db7;
}
.toolbar input,
.toolbar select {
  font-size: 12px;
  padding: 10px 12px;
  background: white;
}
.toolbar button {
  font-size: 12px;
  min-height: 38px;
}
.table-scroll {
  margin-top: 0;
}
table {
  min-width: 840px;
}
th {
  background: #f7f9fc;
  font-size: 11px;
  color: #93a3bb;
}
td {
  color: #7b91b0;
  font-size: 12px;
  vertical-align: middle;
}
td strong {
  color: #536f95;
  font-weight: 550;
}
td.mono {
  color: #9aa9bd;
  font-size: 11px;
}
td:last-child {
  white-space: nowrap;
}
td .text-button {
  padding: 5px;
  font-size: 12px;
}
.badge {
  font-size: 10px;
}
.role-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  color: #32a184;
}
.role-status::before {
  content: '';
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}
.role-status.off {
  color: #9aa7b9;
}
.role-footnote {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 17px 22px;
  background: #fafcff;
  border-top: 1px solid #edf1f8;
  font-size: 11px;
  color: #9cabc1;
}
.role-footnote :deep(.ui-icon) {
  width: 14px;
  height: 14px;
  margin-top: 2px;
}
.role-create {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  min-height: 38px;
}
.department-role-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-bottom: 12px;
}
.department-role-catalog table {
  min-width: 610px;
}
</style>
