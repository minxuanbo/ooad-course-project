<script setup lang="ts">
import { queryPath } from '../lib/http-query.ts'
import type { GetQuery, HttpMethod, System } from '../types/contracts'
import { errorStatus } from '../lib/http-error.ts'
import { ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { api, canRoute, notify, refreshSession, session } from '../api.ts'
import { errorText, RequestGeneration, resourcePageAvailable } from '../lib/presentation.ts'
import PageActions from '../components/PageActions.vue'
import Pagination from '../components/Pagination.vue'
import DeleteConfirmation from '../components/DeleteConfirmation.vue'
import ActionError from '../components/ActionError.vue'
import Modal from '../components/Modal.vue'
import AppIcon from '../components/AppIcon.vue'

const router = useRouter()
const rows = ref<System[]>([]), page = ref(0), total = ref(0), q = ref(''), enabled = ref<'' | NonNullable<GetQuery<'/systems/page'>['enabled']>>('')
const busy = ref(false), saving = ref(false), error = ref(''), actionError = ref<unknown>('')
const editing = ref<(System & { create?: false }) | { create: true } | null>(null), changing = ref<System | null>(null), actionDenied = ref(false)
const form = ref({ code: '', name: '', entryUrl: '' })
const generation = new RequestGeneration()
const may = (method: HttpMethod, path: string) => canRoute(method, path, true)
const canReadConfiguration = () =>
  session.me?.user.managementLevel === 5 && may('GET', '/systems/{id}/configuration')
let active = true

/** 本系统直接进入原有资源维护，外部应用进入当前应用的配置。 */
function canConfigure(system: System) {
  return system.code === 'rbac' ? resourcePageAvailable(canRoute) : canReadConfiguration()
}

function configure(system: System) {
  if (canConfigure(system)) {
    return router.push(system.code === 'rbac' ? '/resources' : '/applications/' + system.id + '/configuration')
  }
}

function canChange(system: System) {
  if (system.enabled) return may('DELETE', '/systems/{id}')
  return may('PATCH', '/systems/{id}') &&
    (system.code === 'rbac' || session.me?.user.managementLevel === 5)
}

const removing = ref<System | null>(null)

/** 删除应用独立授权，受保护的定义不开放删除入口。 */
function canDelete(system: System) {
  return system.code !== 'rbac' && session.me?.user.managementLevel === 5 &&
    may('DELETE', '/systems/{id}/registration')
}

async function remove() {
  const target = removing.value
  if (!target || !canDelete(target)) throw Error('当前账号没有删除该应用的权限。')
  await api(`/systems/${target.id}/registration`, 'DELETE')
}

/** 删除末页唯一记录时退回上一页，沿用当前筛选。 */
function removed() {
  removing.value = null
  return load(rows.value.length === 1 ? Math.max(0, page.value - 1) : page.value)
}

/** 登记目录由数据库筛选计数并分页；晚响应不能覆盖已关闭页面。 */
async function load(next = 0) {
  const version = generation.next()
  busy.value = true
  error.value = ''
  rows.value = []
  try {
    const result = await api(queryPath('/systems/page', {
      page: next, size: 20, q: q.value.trim(), enabled: enabled.value || undefined,
    }))
    if (!generation.current(version)) return
    rows.value = result.items
    total.value = result.total
    page.value = next
  } catch (e) {
    if (generation.current(version)) error.value = errorText(e)
  } finally {
    if (generation.current(version)) busy.value = false
  }
}

/** 新应用立即启用，创建者必须同时能创建和启用应用。 */
function canCreate() {
  return session.me?.user.managementLevel === 5 && may('POST', '/systems') && may('PATCH', '/systems/{id}')
}

/** 应用地址影响受信任来源，仅限可信根五级维护外部应用。 */
function mayEditAddress(code: string) {
  return code !== 'rbac' && session.me?.user.managementLevel === 5 && may('PATCH', '/systems/{id}')
}

/** 独立维护应用资料，编辑时不改变启停状态。 */
function edit(system: System | null = null) {
  if (saving.value || !(system ? may('PATCH', '/systems/{id}') : canCreate())) return
  editing.value = system || { create: true }
  form.value = { code: system?.code || '', name: system?.name || '', entryUrl: system?.entryUrl || '' }
  actionError.value = ''
  actionDenied.value = false
}

function maySaveApplication() {
  return editing.value?.create ? canCreate() : may('PATCH', '/systems/{id}')
}

/** 新建后留在应用列表。若列表超过一页，按新编码定位该行。 */
async function save() {
  if (!editing.value || saving.value || actionDenied.value || !maySaveApplication()) return
  saving.value = true
  actionError.value = ''
  try {
    const target = editing.value
    const name = form.value.name.trim()
    const code = form.value.code.trim()
    const entryUrl = form.value.entryUrl.trim()
    if (target.create) {
      await api('/systems', 'POST', { code, name, ...(entryUrl && { entryUrl }) })
    } else {
      const changed = mayEditAddress(target.code) && entryUrl !== (target.entryUrl || '')
      await api(`/systems/${target.id}`, 'PATCH', { name, ...(changed && { entryUrl }) })
    }
    if (!active) return
    editing.value = null
    notify(target.create ? '应用已创建并启用。请通过角色授予员工登录资格。' : '应用资料已保存。')
    if (target.create) {
      q.value = total.value >= 20 || q.value.trim() || enabled.value ? code : ''
      enabled.value = ''
    }
    await load(target.create ? 0 : page.value)
  } catch (e) {
    actionError.value = e
    if (errorStatus(e) === 403) actionDenied.value = true
  } finally {
    saving.value = false
  }
}

/** 启用和停用前先显示对登录及权限请求的影响。 */
function change(system: System) {
  if (saving.value || !canChange(system)) return
  changing.value = system
  actionError.value = ''
  actionDenied.value = false
}

/** 停用影响下一请求，重新启用使用原编号及现有授权。 */
async function confirmChange() {
  const system = changing.value
  if (!system || saving.value || actionDenied.value || !canChange(system)) return
  const stopping = system.enabled
  let statusSaved = false
  saving.value = true
  actionError.value = ''
  try {
    if (stopping) await api(`/systems/${system.id}`, 'DELETE')
    else await api(`/systems/${system.id}`, 'PATCH', { enabled: true })
    statusSaved = true
    changing.value = null
    notify('应用启用状态已更新。')
    await refreshSession()
    await load(page.value)
  } catch (e) {
    if (statusSaved) {
      notify('应用状态已更新。会话刷新失败，请重新读取应用列表。')
      return
    }
    actionError.value = e
    if (errorStatus(e) === 403) actionDenied.value = true
  } finally {
    saving.value = false
  }
}

onMounted(() => load())
onUnmounted(() => {
  active = false
  generation.cancel()
})
</script>
<template>
  <PageActions :busy="busy || saving" @refresh="load(page)">
    <button
      v-if="canCreate()"
      type="button"
      class="primary icon-label"
      :disabled="busy || saving"
      @click="edit()"
    >
      <AppIcon name="plus" />新增应用
    </button>
  </PageActions>
  <section class="card panel">
    <form class="toolbar" @submit.prevent="load(0)">
      <label>搜索应用<input v-model="q" maxlength="100" placeholder="系统名称或编码" /></label>
      <label>启用状态<select v-model="enabled"><option value="">全部</option><option value="true">已启用</option><option value="false">已停用</option></select></label>
      <button class="primary" :disabled="busy || saving">查询</button>
    </form>
    <p class="muted">应用停用期间仍可配置 API 和权限。启用后，获授权的员工可以登录。</p>
    <p v-if="error" class="error" role="alert">{{ error }}<button class="secondary" :disabled="busy" @click="load(page)">重试</button></p>
    <div class="table-scroll"><table>
      <thead><tr><th>系统名称</th><th>稳定编码</th><th>启用状态</th><th>操作</th></tr></thead>
      <tbody><tr v-for="system in rows" :key="system.id">
        <td>{{ system.name }}</td><td class="mono">{{ system.code }}</td>
        <td><span class="badge" :class="{ green: system.enabled }">{{ system.enabled ? '已启用' : '已停用' }}</span></td>
        <td class="row-actions">
          <button v-if="canConfigure(system)" class="text-button" :disabled="busy || saving" @click="configure(system)">
            {{ system.code === 'rbac' ? '资源与API' : '配置应用' }}
          </button>
          <button v-if="may('PATCH', '/systems/{id}')" class="text-button" :disabled="saving" title="需具备应用资料维护权限" @click="edit(system)">编辑</button>
          <button v-if="canChange(system)" class="text-button" :class="{ danger: system.enabled }" :disabled="saving" title="需具备对应启用或停用权限" @click="change(system)">{{ system.enabled ? '停用' : '启用' }}</button>
          <button v-if="canDelete(system)" class="text-button danger"
            :disabled="busy || saving" @click="removing = system">删除</button>
        </td>
      </tr><tr v-if="!rows.length"><td colspan="4" class="empty">{{ busy ? '正在读取应用…' : error ? '应用读取失败' : '暂无匹配应用' }}</td></tr></tbody>
    </table></div>
    <Pagination :page="page" :size="20" :total="total" :busy="busy || saving" @change="load" />
  </section>
  <Modal v-if="editing" :title="editing.create ? '新增应用' : '编辑应用资料'" :busy="saving" @close="editing = null">
    <form @submit.prevent="save">
      <label>系统编码<input v-model="form.code" required maxlength="100" pattern="[a-z0-9][a-z0-9_-]*" :disabled="!editing.create || saving" /></label>
      <label>系统名称<input v-model="form.name" required maxlength="191" :disabled="saving" /></label>
      <template v-if="editing.create || mayEditAddress(editing.code)">
        <label>应用地址（可选）
          <input v-model="form.entryUrl" type="url" maxlength="512" placeholder="https://example.com"
            :disabled="saving" aria-describedby="application-url-help" />
        </label>
        <p id="application-url-help" class="muted">配置后，员工可从工作台打开应用。请只填写受信任的网址，该站点将可调用身份接口。</p>
      </template>
      <p v-if="editing.create" class="muted">创建后自动启用。只有获授登录资格的员工才能登录。</p>
      <ActionError :error="actionError" title="应用资料未保存" />
      <footer class="dialog-actions"><button type="button" class="secondary" :disabled="saving" @click="editing = null">取消</button><button v-if="!actionDenied && maySaveApplication()" class="primary" :disabled="saving || !form.name.trim()">保存</button></footer>
    </form>
  </Modal>
  <Modal v-if="changing" :title="changing.enabled ? '停用应用' : '启用应用'" :busy="saving" @close="changing = null">
    <p>{{ changing.name }}</p>
    <p>{{ changing.enabled
      ? '停用后，后续身份和权限请求立即被拒绝。应用编号、原有授权和历史日志保留，可以重新启用。'
      : '启用后，持有登录资格的员工可以登录。已有配置和授权会继续生效。' }}</p>
    <ActionError :error="actionError" :title="changing.enabled ? '应用未停用' : '应用未启用'" />
    <footer class="dialog-actions">
      <button class="secondary" :disabled="saving" @click="changing = null">取消</button>
      <button v-if="!actionDenied && canChange(changing)" class="primary" :disabled="saving" @click="confirmChange">{{ changing.enabled ? '确认停用' : '确认启用' }}</button>
    </footer>
  </Modal>
  <DeleteConfirmation v-if="removing" kind="应用" :target="removing"
    :allowed="!!canDelete(removing)" :remove="remove" @close="removing = null" @removed="removed" />
</template>
