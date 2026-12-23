<script setup lang="ts">
import EmployeeImport from '../components/EmployeeImport.vue'
import ActionError from '../components/ActionError.vue'
import { queryPath } from '../lib/http-query.ts'
import type { Department, GetQuery, User } from '../types/contracts'
import { errorStatus } from '../lib/http-error.ts'
import { computed, nextTick, ref, onMounted, onUnmounted } from 'vue'
import { api, canRoute, notify, session, refreshSession } from '../api.ts'
import { canEditUserRoles, errorText, organizationRows, RequestGeneration } from '../lib/presentation.ts'
import Modal from '../components/Modal.vue'
import Pagination from '../components/Pagination.vue'
import UserRoleEditor from '../components/UserRoleEditor.vue'
import EffectivePermissions from '../components/EffectivePermissions.vue'
import PageActions from '../components/PageActions.vue'
const rows = ref<User[]>([]),
  departments = ref<(Department & { depth: number })[]>([]),
  total = ref(0),
  page = ref(0),
  size = ref(20),
  busy = ref(false),
  error = ref('')
type UserFilters = { q: string; departmentId: string; enabled: '' | NonNullable<GetQuery<'/users'>['enabled']> }
const filters = ref<UserFilters>({ q: '', departmentId: '', enabled: '' }),
  editing = ref<Pick<User, 'id' | 'name' | 'writable'> | null>(null),
  moving = ref<User | null>(null),
  moveTo = ref(''),
  saving = ref(false),
  actionError = ref<unknown>('')
const disabling = ref<User | null>(null)
const actionDenied = ref(false)
const assigningInitialRoles = ref(false)
const generation = new RequestGeneration()
let appliedFilters = { ...filters.value }
let departmentScope: string | null = null
type CreateForm = {
  username: string
  name: string
  departmentId: string
  password: string
  phone: string
  position: string
}
const emptyCreateForm = (): CreateForm => ({
  username: '',
  name: '',
  departmentId: '',
  password: '',
  phone: '',
  position: '',
})
const creating = ref(false),
  createForm = ref<CreateForm>(emptyCreateForm()),
  createSaving = ref(false),
  createError = ref<unknown>(''),
  createDenied = ref(false),
  permissionsUser = ref<User | null>(null)
/** 组织筛选使用全量树，调动目标只列出当前管理子树。 */
const moveDepartments = computed(() => {
  const actor = session.me?.user
  if (!actor) return []
  if (actor.globalScope === true) return departments.value
  const indexed = new Map(departments.value.map((department) => [department.id, department]))
  return departments.value.filter((department) => {
    for (let ancestor: Department | undefined = department; ancestor; ancestor = ancestor.parentId === null ? undefined : indexed.get(ancestor.parentId)) {
      if (ancestor.id === actor.departmentId) return true
    }
    return false
  })
})

const importing = ref(false)
const mayImport = computed(() =>
  canRoute('GET', '/users/import/template') &&
  canRoute('POST', '/users/import/preview') &&
  canRoute('POST', '/users/import/confirm'),
)

/** 批量导入成功后回到人员第一页，避免旧筛选掩盖新增员工。 */
function imported() {
  importing.value = false
  resetFilters()
}

const mayCreate = computed(() =>
  canRoute('POST', '/users') && canRoute('GET', '/departments/tree'),
)
const mayAssignInitialRoles = computed(() =>
  (session.me?.user.managementLevel ?? 1) > 1 && canEditUserRoles({ writable: true }, canRoute),
)
const passwordLengthValid = computed(() =>
  new TextEncoder().encode(createForm.value.password).length <= 72,
)

/** 人员详情读取单独授权，适用于人员列表中的所有员工。 */
const mayViewEffectivePermissions = computed(() => canRoute('GET', '/users/{id}/permissions'))

const canSelectMoveTarget = computed(() =>
  moveDepartments.value.some((department) => String(department.id) === moveTo.value),
)

/** 缓存仅属于当前人员页；身份、范围或路由变化时必须重新读取，不缓存鉴权结论。 */
function scopeKey() {
  const user = session.me?.user
  return JSON.stringify([
    session.token,
    user?.id,
    user?.departmentId,
    user?.globalScope,
    user?.routes?.map((route) => `${route.method} ${route.path}`).sort(),
  ])
}
/** 翻页筛选复用当前范围的成功树；失败和范围变化不能当作空树继续查询。 */
async function load(next = 0, criteria = filters.value) {
  const requested = { ...criteria }
  if (!canRoute('GET', '/users')) return
  const version = generation.next()
  busy.value = true
  error.value = ''
  rows.value = []
  try {
    const scope = scopeKey()
    if (departmentScope !== scope) {
      departments.value = []
      departmentScope = null
      const tree = canRoute('GET', '/departments/tree') ? await api('/departments/tree') : []
      if (!generation.current(version) || scopeKey() !== scope) return
      departments.value = organizationRows(tree)
      departmentScope = scope
      if (
        requested.departmentId &&
        !tree.some((item) => String(item.id) === requested.departmentId)
      ) {
        if (filters.value.departmentId === requested.departmentId) filters.value.departmentId = ''
        requested.departmentId = ''
        next = 0
      }
    }
    const { q, departmentId, enabled } = requested
    const result = await api(queryPath('/users', {
      page: next, size: size.value,
      q: q ? q.trim() : undefined,
      departmentId: departmentId ? Number(departmentId) : undefined,
      enabled: enabled || undefined,
    }))
    if (generation.current(version)) {
      if (scopeKey() !== scope) {
        departments.value = []
        departmentScope = null
        error.value = '身份或管理范围已变化，请重新查询。'
        return
      }
      appliedFilters = requested
      rows.value = result.items
      total.value = result.total
      page.value = next
    }
  } catch (e) {
    if (generation.current(version)) {
      if (departmentScope !== scopeKey()) {
        departments.value = []
        departmentScope = null
      }
      error.value = errorText(e)
    }
  } finally {
    if (generation.current(version)) busy.value = false
  }
}
/** 显式刷新可取得他人新增/改名/删除的部门；不依赖跨请求授权缓存。 */
async function refreshDepartments() {
  const version = generation.next()
  departmentScope = null
  departments.value = []
  rows.value = []
  busy.value = true
  error.value = ''
  try {
    await refreshSession()
    if (generation.current(version)) await load(0)
  } catch (e) {
    if (generation.current(version)) error.value = errorText(e)
  } finally {
    if (generation.current(version)) busy.value = false
  }
}
const profileTarget = ref<User | null>(null)
const profile = ref({ name: '', phone: '', position: '' })
const mayEditProfile = computed(() => canRoute('PUT', '/users/{id}/profile'))

/** 使用独立草稿，取消或保存冲突都不影响表格原值。 */
function openProfile(user: User) {
  profileTarget.value = user
  profile.value = { name: user.name, phone: user.phone ?? '', position: user.position ?? '' }
  actionError.value = ''
  actionDenied.value = false
}

/** 仅替换个人资料，服务端再次验证权限、目标和登录标识。 */
async function saveProfile() {
  const user = profileTarget.value
  const name = profile.value.name.trim()
  if (!user?.writable || !name || !mayEditProfile.value || saving.value || actionDenied.value) return
  saving.value = true
  actionError.value = ''
  try {
    await api(`/users/${user.id}/profile`, 'PUT', {
      name,
      phone: profile.value.phone.trim() || null,
      position: profile.value.position.trim() || null,
    })
  } catch (e) {
    await handleWriteFailure(e)
    return
  } finally {
    saving.value = false
  }
  profileTarget.value = null
  notify('员工资料已更新。')
  if (user.id === session.me?.user.id) await refreshSession()
  await load(page.value, appliedFilters)
}

/** 失权后阻止再次提交，按已应用的条件重读列表，保留未提交的搜索词。 */
async function handleWriteFailure(e: unknown) {
  actionError.value = e
  if (errorStatus(e) === 403) {
    actionDenied.value = true
    await load(page.value, appliedFilters)
  }
}

async function disable(user: User) {
  if (actionDenied.value || saving.value) return
  saving.value = true
  actionError.value = ''
  try {
    await api(`/users/${user.id}/status`, 'PATCH', { enabled: false })
    notify('账号已停用。')
    disabling.value = null
    await load(page.value, appliedFilters)
  } catch (e) {
    await handleWriteFailure(e)
  } finally {
    saving.value = false
  }
}
async function move() {
  if (!moving.value || actionDenied.value || saving.value || !canSelectMoveTarget.value) return
  saving.value = true
  actionError.value = ''
  try {
    const movingSelf = moving.value.id === session.me?.user.id
    await api(`/users/${moving.value.id}/department`, 'PUT', {
      departmentId: Number(moveTo.value),
    })
    moving.value = null
    notify('部门归属已更新，岗位未变。')
    if (movingSelf) await refreshSession()
    await load(page.value, appliedFilters)
  } catch (e) {
    await handleWriteFailure(e)
  } finally {
    saving.value = false
  }
}
/** 角色编辑既可从列表打开，也可接续刚保存的员工。 */
function editRoles(user: Pick<User, 'id' | 'name' | 'writable'>, initial = false) {
  assigningInitialRoles.value = initial
  editing.value = user
}

/** 关闭角色选择，跳过初始分配时不写入角色。 */
function closeRoles() {
  editing.value = null
  assigningInitialRoles.value = false
}
function openMove(user: User) {
  moving.value = user
  moveTo.value = String(user.departmentId)
  actionError.value = ''
  actionDenied.value = false
}
async function saved() {
  const editingSelf = editing.value && editing.value.id === session.me?.user.id
  closeRoles()
  try {
    if (editingSelf) await refreshSession()
    await load(page.value, appliedFilters)
  } catch (e) {
    rows.value = []
    departments.value = []
    departmentScope = null
    error.value = errorText(e)
  }
}
/** 重置只影响当前人员筛选，重新从首个数据库页查询。 */
function resetFilters() {
  filters.value = { q: '', departmentId: '', enabled: '' }
  load(0)
}
/** 展示目标与停用影响，确认前不发送写请求。 */
function openDisable(user: User) {
  disabling.value = user
  actionError.value = ''
  actionDenied.value = false
}
/** 新增员工入口默认落在本人所在子树，提交后清空口令并重新载入列表。 */
function openCreate() {
  createForm.value = emptyCreateForm()
  const current = moveDepartments.value.find((item) => item.id === session.me?.user.departmentId)
  if (current) createForm.value.departmentId = String(current.id)
  createError.value = ''
  createDenied.value = false
  creating.value = true
}
/** 成功或取消后释放表单及口令，业务写入由后端重验范围。 */
function closeCreate() {
  creating.value = false
  createForm.value = emptyCreateForm()
}
/** 先提交员工，再按提交入口打开已有的角色授权流程。 */
async function createEmployee(event: SubmitEvent) {
  if (createSaving.value || createDenied.value || !mayCreate.value || !passwordLengthValid.value) return
  const assignAfterCreate = event.submitter?.getAttribute('value') === 'assign-roles'
  createSaving.value = true
  createError.value = ''
  const { username, name, departmentId, password, phone, position } = createForm.value
  try {
    const created = await api('/users', 'POST', {
      username: username.trim(),
      name: name.trim(),
      departmentId: Number(departmentId),
      password,
      phone: phone.trim() || undefined,
      position: position.trim() || undefined,
    })
    closeCreate()
    if (assignAfterCreate) {
      await nextTick()
      if (mayAssignInitialRoles.value) {
        editRoles({ id: created.id, name: created.name, writable: true }, true)
      }
    }
    notify('员工已新增。')
    await load(0)
  } catch (e) {
    createError.value = e
    if (errorStatus(e) === 403) createDenied.value = true
  } finally {
    createSaving.value = false
  }
}
onMounted(() => load())
onUnmounted(() => generation.cancel())
</script>
<template>
  <PageActions :busy="busy || saving" @refresh="refreshDepartments">
    <button v-if="mayImport" class="primary" type="button" :disabled="busy || saving" @click="importing = true">
      批量导入
    </button>
  </PageActions>
  <EmployeeImport v-if="mayImport && importing" @close="importing = false" @imported="imported" />
  <section class="card">
    <form class="toolbar user-filters" @submit.prevent="load(0)">
      <label>
        搜索人员
        <input v-model="filters.q" maxlength="100" placeholder="姓名或工号" />
      </label>
      <label>
        部门及下级
        <select v-model="filters.departmentId" :disabled="!canRoute('GET', '/departments/tree')">
          <option value="">全部部门</option>
          <option v-for="item in departments" :key="item.id" :value="String(item.id)">
            {{ '　'.repeat(item.depth) + item.name }}
          </option>
        </select>
      </label>
      <label>
        账号状态
        <select v-model="filters.enabled">
          <option value="">全部</option>
          <option value="true">启用</option>
          <option value="false">停用</option>
        </select>
      </label>
      <button class="primary" :disabled="busy || saving">查询</button>
      <button type="button" class="secondary" :disabled="busy || saving" @click="resetFilters">
        重置
      </button>
      <button
        v-if="mayCreate"
        type="button"
        class="secondary"
        :disabled="busy || saving || !moveDepartments.length"
        :title="!moveDepartments.length ? '需要部门树读取权限以选择归属' : ''"
        @click="openCreate"
      >
        新增员工
      </button>
    </form>
  </section>
  <p v-if="error" class="error card panel" role="alert">
    {{ error }}
    <button class="secondary" :disabled="busy" @click="load(page)">重试</button>
  </p>
  <p class="muted">
    具备人员读取权即可查询全部部门。局部管理者只可维护范围内级别低于本人的人员。
  </p>
  <section class="card table-scroll">
    <table>
      <thead>
        <tr>
          <th>姓名 / 工号</th>
          <th>所属部门</th>
          <th>电话号码</th>
          <th>职位</th>
          <th>当前角色</th>
          <th>账号状态</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="user in rows" :key="user.id">
          <td>
            {{ user.name }}
            <small>{{ user.username }}</small>
          </td>
          <td>{{ user.departmentName }}</td>
          <td>{{ user.phone || '未提供' }}</td>
          <td>{{ user.position || '未提供' }}</td>
          <td>
            <span
              v-for="role in user.roles"
              :key="role.id"
              class="badge"
              :class="role.enabled ? 'blue' : 'red'"
            >
              {{ role.name }}{{ role.enabled ? '' : ' · 停用' }}
            </span>
            <span v-if="!user.roles.length" class="muted">未授予角色</span>
          </td>
          <td>
            <span class="badge" :class="user.enabled ? 'green' : 'red'">
              {{ user.enabled ? '启用' : '停用' }}
            </span>
          </td>
          <td class="row-actions">
            <button
              v-if="user.writable && mayEditProfile"
              class="text-button"
              :disabled="saving"
              @click="openProfile(user)"
            >
              编辑
            </button>
            <button
              class="text-button"
              v-if="canRoute('GET', '/users/{id}/roles')"
              :disabled="saving"
              @click="editRoles(user)"
            >
              {{ canEditUserRoles(user, canRoute) ? '调整角色' : '查看角色' }}
            </button>
            <button
              class="text-button"
              v-if="mayViewEffectivePermissions"
              :disabled="saving"
              @click="permissionsUser = user"
            >
              有效权限
            </button>
            <button
              class="text-button"
              v-if="user.writable &&
                canRoute('PUT', '/users/{id}/department') &&
                canRoute('GET', '/departments/tree')"
              :disabled="saving"
              @click="openMove(user)"
            >
              调动归属
            </button>
            <button
              class="text-button danger"
              v-if="user.writable && user.enabled && canRoute('PATCH', '/users/{id}/status')"
              :disabled="saving"
              @click="openDisable(user)"
            >
              停用
            </button>
          </td>
        </tr>
        <tr v-if="!rows.length">
          <td colspan="7" class="empty">
            {{ busy ? '正在读取人员…' : error ? '人员读取失败' : '没有符合条件的人员' }}
          </td>
        </tr>
      </tbody>
    </table>
    <Pagination :page="page" :size="size" :total="total" :busy="busy || saving" @change="load" />
  </section>
  <UserRoleEditor
    v-if="editing"
    :key="editing.id"
    :user="editing"
    :initial-assignment="assigningInitialRoles"
    @close="closeRoles"
    @saved="saved"
    @invalidated="load(page)"
  />
  <Modal
    v-if="permissionsUser && mayViewEffectivePermissions"
    :key="permissionsUser.id"
    :title="permissionsUser.name + ' · 有效权限'"
    wide
    @close="permissionsUser = null"
  >
    <EffectivePermissions :user-id="permissionsUser.id" />
    <footer class="dialog-actions">
      <button class="secondary" @click="permissionsUser = null">关闭</button>
    </footer>
  </Modal>
  <Modal v-if="profileTarget" title="编辑员工" :busy="saving" @close="profileTarget = null">
    <form @submit.prevent="saveProfile">
      <label>
        工号
        <input :value="profileTarget.username" readonly />
      </label>
      <label>
        姓名
        <input v-model="profile.name" required maxlength="100" :disabled="saving" />
      </label>
      <label>
        手机号（可选）
        <input v-model="profile.phone" type="tel" maxlength="32" autocomplete="off" :disabled="saving" />
      </label>
      <p class="muted">更换或清空手机号后，原号码将不能再作为手机号登录。工号仍可使用。</p>
      <label>
        岗位（可选）
        <input v-model="profile.position" maxlength="191" :disabled="saving" />
      </label>
      <ActionError :error="actionError" title="员工资料未保存" />
      <footer class="dialog-actions">
        <button type="button" class="secondary" :disabled="saving" @click="profileTarget = null">
          取消
        </button>
        <button v-if="mayEditProfile && !actionDenied" type="submit" class="primary"
          :disabled="saving || !profile.name.trim()">
          保存
        </button>
      </footer>
    </form>
  </Modal>
  <Modal v-if="creating" title="新增员工" :busy="createSaving" @close="closeCreate">
    <form @submit.prevent="createEmployee">
      <label>
        工号
        <input v-model="createForm.username" required maxlength="100" placeholder="保留前导零" />
      </label>
      <label>
        姓名
        <input v-model="createForm.name" required maxlength="100" />
      </label>
      <label>
        所属部门
        <select v-model="createForm.departmentId" required>
          <option v-for="item in moveDepartments" :key="item.id" :value="String(item.id)">
            {{ '　'.repeat(item.depth) + item.name }}
          </option>
        </select>
      </label>
      <label>
        初始口令
        <input v-model="createForm.password" type="password" required autocomplete="new-password" />
      </label>
      <label>
        手机号（可选）
        <input v-model="createForm.phone" type="tel" maxlength="32" autocomplete="tel" />
      </label>
      <label>
        岗位（可选）
        <input v-model="createForm.position" maxlength="191" />
      </label>
      <p class="muted">初始口令由服务端哈希保存。课程档案独立维护。</p>
      <p v-if="mayAssignInitialRoles" class="muted">可直接新增空角色员工，或保存后继续分配初始角色。</p>
      <p v-if="!passwordLengthValid" class="error" role="alert">初始口令最多 72 个 UTF-8 字节。</p>
      <ActionError :error="createError" title="员工未创建" />
      <footer class="dialog-actions">
        <button type="button" class="secondary" :disabled="createSaving" @click="closeCreate">
          取消
        </button>
        <button v-if="mayCreate && !createDenied" type="submit" class="primary"
          :disabled="createSaving || !createForm.departmentId || !passwordLengthValid">
          确认新增
        </button>
        <button v-if="mayCreate && mayAssignInitialRoles && !createDenied"
          type="submit" value="assign-roles" class="secondary"
          :disabled="createSaving || !createForm.departmentId || !passwordLengthValid">
          新增并分配角色
        </button>
      </footer>
    </form>
  </Modal>
  <Modal v-if="moving" title="调动部门归属" :busy="saving" @close="moving = null">
    <p>{{ moving.name }} · {{ moving.username }}</p>
    <p class="muted">仅修改权限系统内的部门归属，不修改职位。</p>
    <form @submit.prevent="move">
      <label>
        目标部门
        <select v-model="moveTo" required>
          <option v-for="item in moveDepartments" :key="item.id" :value="String(item.id)">
            {{ '　'.repeat(item.depth) + item.name }}
          </option>
        </select>
      </label>
      <ActionError :error="actionError" title="部门归属未更改" />
      <p v-if="actionDenied" class="error">
        权限或范围已变化，本次操作已禁用；请关闭弹窗并刷新后重新进入。
      </p>
      <footer class="dialog-actions">
        <button type="button" class="secondary" :disabled="saving" @click="moving = null">
          取消
        </button>
        <button class="primary" v-if="!actionDenied && canRoute('PUT', '/users/{id}/department')"
          :disabled="saving || !canSelectMoveTarget">
          确认调动
        </button>
      </footer>
    </form>
  </Modal>
  <Modal v-if="disabling" title="确认停用账号" :busy="saving" @close="disabling = null">
    <p>
      停用 {{ disabling.name }}（{{
        disabling.username
      }}）？现有管理会话随后失效，部门和角色关联保留。
    </p>
    <ActionError :error="actionError" title="账号未停用" />
    <p v-if="actionDenied" class="error">
      权限或范围已变化，本次操作已禁用；请关闭弹窗并刷新后重新进入。
    </p>
    <footer class="dialog-actions">
      <button class="secondary" :disabled="saving" @click="disabling = null">取消</button>
      <button class="primary" v-if="!actionDenied && canRoute('PATCH', '/users/{id}/status')" :disabled="saving" @click="disable(disabling)">
        确认停用
      </button>
    </footer>
  </Modal>
</template>
<style scoped>
.toolbar {
  padding: 20px 22px;
}
.toolbar label {
  color: #8d9eb7;
  font-size: 11px;
}
.toolbar input,
.toolbar select {
  border-color: #e0e7f1;
  font-size: 12px;
  padding: 10px 12px;
  background: white;
}
.toolbar button {
  font-size: 12px;
  min-height: 38px;
}
th {
  background: #f7f9fc;
  color: #94a4bc;
  font-size: 11px;
}
td {
  color: #7b90b0;
  font-size: 12px;
  vertical-align: middle;
}
td small {
  color: #a0b0c7;
  font-size: 10px;
  margin-top: 5px;
}
td .badge {
  font-size: 11px;
}
td .text-button {
  font-size: 12px;
  padding: 5px;
}
.muted {
  color: #91a2bd;
  font-size: 12px;
}
</style>
